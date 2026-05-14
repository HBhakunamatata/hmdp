package com.hmdp.utils;

import static com.hmdp.utils.RedisConstants.CACHE_REFRESH_LOCK_PREFIX;
import static com.hmdp.utils.RedisConstants.CACHE_REFRESH_LOCK_TTL;
import static com.hmdp.utils.RedisConstants.CACHE_THROUGH_NULL_TTL;
import static com.hmdp.utils.RedisConstants.CACHE_THROUGH_NULL_VALUE;

import cn.hutool.core.thread.ThreadFactoryBuilder;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.RandomUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import java.time.LocalDateTime;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import javax.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * @description:
 * @author: Mr.Han
 * @create: 2026-04-25 20:59
 */
@Slf4j
@Component
public class CacheUtil {

    private static final int RETRY_LIMIT = 20;

    private final StringRedisTemplate stringRedisTemplate;

    @Resource
    private RedisLock lock;

    private static final ThreadPoolExecutor CACHE_REBUILD_EXECUTOR = new ThreadPoolExecutor(
        10, 20, 60L, TimeUnit.SECONDS,
        new LinkedBlockingQueue<>(100),
        new ThreadFactoryBuilder().setNamePrefix("rebuild-cache-").build(),
        // 拒绝策略：CallerRunsPolicy - 线程池满时由调用方线程同步执行重建，保证任务不丢失
        new ThreadPoolExecutor.CallerRunsPolicy()
    );

    public CacheUtil(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }

    /**
     * 将对象转换成json-string存入redis中，并设置随机时延 + TTL
     * @param key
     * @param entity
     * @param time
     * @param unit
     * @param <R>
     */
    public <R> void setString(String key, R entity, long time, TimeUnit unit) {
        // 解决“缓存雪崩”隐患：基础时间 + 随机时间
        long actualTTL = time + RandomUtil.randomLong(time / 10);
        stringRedisTemplate.opsForValue().set(key, JSONUtil.toJsonStr(entity), actualTTL, unit);
    }

    /**
     * 将对象转换成LogicExpiryData-json存入redis中，并设置随机时延 + TTL(物理TTL)
     * @param key
     * @param data
     * @param logicalExpiryTime
     * @param unit
     * @param <R>
     */
    public <R> void setStringWithLogicalExpire(String key, R data, long logicalExpiryTime, TimeUnit unit) {
        // 1. 构造逻辑过期数据对象
        LogicExpireData logicExpireData = new LogicExpireData();
        logicExpireData.setData(data);

        // 解决【缓存雪崩】：物理 TTL = 逻辑过期时间 + 随机扰动
        long randomOffset = RandomUtil.randomLong(unit.toSeconds(logicalExpiryTime) / 10);
        // 2. 计算逻辑过期时间：当前时间 + 用户指定时间
        LocalDateTime logicalExpireTime = LocalDateTime.now().plusSeconds(unit.toSeconds(logicalExpiryTime) + randomOffset);
        logicExpireData.setExpireTime(logicalExpireTime);

        // 3.【关键】物理过期时间一定要比逻辑过期时间长！
        // 比如逻辑过期是 30min，物理 TTL 可以设为 60min，确保异步重建有充足时间执行
        long physicalTTL = unit.toSeconds(logicalExpiryTime) * 2 + randomOffset;

        // 4. 写入 Redis
        setString(key, logicExpireData, physicalTTL, TimeUnit.SECONDS);
    }

    @Deprecated
    public <R, ID> R plainQueryById(String keyPrefix, ID id,
        Class<R> tClass, long time, TimeUnit unit, Function<ID, R> dbFallback) {
        final String key = keyPrefix + id;
        // 在redis中查询
        String json = stringRedisTemplate.opsForValue().get(key);

        // 缓存不为空
        if (!StrUtil.isBlank(json)) {
            // 排除缓存穿透
            if (CACHE_THROUGH_NULL_VALUE.equals(json)) {
                return null;
            }
            R result = JSONUtil.toBean(json, tClass);
            return result;
        }
        // redis中不存在，使用前往数据库查询
        R entity = dbFallback.apply(id);
        // 数据库中不存在，直接404
        if (entity == null) {
            // 防止缓存穿透，添加空对象
            cacheNull(key);
            return null;
        }
        // 数据库中存在，在redis中存储数据，并刷新TTL
        setString(key, entity, time, unit);
        return entity;
    }

    /**
     * 查询逻辑：查缓存 -> 尝试加锁一次 -> 再查缓存 -> 委托给其他线程重建缓存（原则：减少阻塞等待，快速失败）
     * 1. 查询缓存，有四种结果：
     *              1） 防止缓存穿透设置的null值，直接返回null
     *              2） 没有缓存的数据，直接返回null或者同步加载缓存
     *              3） 有缓存的数据且没有过期，解析返回
     *              4） 有缓存的数据但已经过期，尝试加锁一次并进入重建缓存流程
     * 2. 尝试加分布式锁一次
     *              如果加锁失败，直接返回null
     *              如果加锁成功，再次查询缓存判断，如步骤1，
     *              如果还是需要重建缓存，则将重建流程委托到其他线程，将释放锁的标志设置为true，然后直接返回null
     *              最后根据释放锁的标志判断并将查询流程加的锁释放
     * 3. 重建缓存线程
     *              数据库查询，如果没有，则缓存空值；如果有数据，则数据缓存。
     *              然后将查询流程加的锁释放
     */
    public <R, ID> R getByIdWithLogicalExpiry(
        String keyPrefix, ID id, Class<R> type, Function<ID, R> dbFallback, Long cacheTTL, TimeUnit unit) {

        final String key = keyPrefix + id;
        CacheLogicExpiryResult<R> result = readLogicalExpiryData(key, type);

        if (result.isNull()) {
            // 排除缓存穿透
            return null;
        }
        if (result.isEmpty()) {
            // 缓存彻底不存在（冷数据/第一次访问）
            // 对于逻辑过期方案，缓存通常由后台预热。如果数据彻底不存在，建议直接走同步加载或返回空
            return null;
            // 方案二：进行一次同步的“双检加锁”重建，或者直接查库并存入缓存
            // return rebuildSync(key, id, dbLookup, time, unit);
        }

        // 2. 未过期直接返回
        if (!result.isExpired()) {
            return result.getData();
        }

        // 缓存过期，加锁开始重建缓存
        final String lockValue;
        if (null != (lockValue = lock.tryLock(CACHE_REFRESH_LOCK_PREFIX + id,
            CACHE_REFRESH_LOCK_TTL, TimeUnit.SECONDS))) {

            // 用于finally块 判断是否将解锁的任务移交给异步线程了
            boolean handedOver = false;

            try {
                // 重试前再次在redis中查询，Double Check
                CacheLogicExpiryResult<R> doubleCheck = readLogicalExpiryData(key, type);

                if (doubleCheck.isNull()) {
                    return null;
                }
                // 如果已被别人刷新（不再过期了），直接返回最新值
                if (!doubleCheck.isEmpty() && !doubleCheck.isExpired()) {
                    return doubleCheck.getData();
                }

                // 开启异步重建
                CACHE_REBUILD_EXECUTOR.submit(() -> {
                    try {
                        // 查库
                        R newData = dbFallback.apply(id);
                        // 处理数据库也不存在的情况（穿透）
                        if (newData == null) {
                            // 缓存空值，物理 TTL 设置短一些
                            cacheNull(key);
                        } else {
                            setStringWithLogicalExpire(key, newData, cacheTTL, unit);
                        }
                    } catch (Exception e) {
                        log.error("缓存重建异常", e);
                    } finally {
                        lock.unlock(CACHE_REFRESH_LOCK_PREFIX + id, lockValue);
                    }
                });

                handedOver = true;
            } finally {
                if (!handedOver) {
                    lock.unlock(CACHE_REFRESH_LOCK_PREFIX + id, lockValue);
                }
            }
        }
        return result.getData();
    }

    /**
     * 查询逻辑
     * DCL 1.查缓存 -> 2.抢锁 -> 3.查缓存 -> 4.查DB
     * 1.去redis中查询，返回值有三种情况，如果缓存中有数据，判断是否是防止内存穿透而设置的空值，
     *                                                 如果是空值，则返回null
     *                                                 如果不是空值（合法值），则刷新有效期后直接返回
     * 2.如果redis中不存在（加锁构建缓存流程）
     *   尝试加互斥锁，若失败，等随机时延后再次尝试，并设置最大重试次数，超过后直接返回null
     *               若成功，先去数据库中查询数据，如果不存在（缓存穿透），则根据请求id设置缓存空值，并返回404
     *                                        如果存在，则将数据缓存在redis中，并设置固定+随机时长的存活期，然后返回数据
     * @param id
     * @return
     */
    public <R, ID> R getByIdWithMutex(
        String keyPrefix, ID id, Class<R> type, Function<ID, R> dbFallback,
        long time, TimeUnit unit, String lockPrefix) {

        final String key = keyPrefix + id;
        // 1.在redis中查询
        // 1.1 redis中存在，直接返回
        CacheResult<R> cacheResult = readFromCache(key, type);
        if (!cacheResult.isEmpty()) {
            return cacheResult.isNull() ? null : cacheResult.getData();
        }

        // 1.2 redis中不存在，尝试加锁使用前往数据库查询
        String lockValue = "";
        int timeLimit = 0;
        try {
            while (null == (lockValue = lock.tryLock(lockPrefix + id,
                CACHE_REFRESH_LOCK_TTL, TimeUnit.SECONDS))) {
                // 50ms - 100ms 随机波动 防止周期性拥堵
                TimeUnit.MILLISECONDS.sleep(50L + RandomUtil.randomInt(50));
                // 重试前再次在redis中查询
                cacheResult = readFromCache(key, type);
                if (!cacheResult.isEmpty()) {
                    return cacheResult.isNull() ? null : cacheResult.getData();
                }
                //
                if (++timeLimit > RETRY_LIMIT) {
                    return null;
                }
            }
            // 2. 成功加锁后再次从缓存中查询
            cacheResult = readFromCache(key, type);
            if (!cacheResult.isEmpty()) {
                return cacheResult.isNull() ? null : cacheResult.getData();
            }

            // 3. 如果缓存中还是没有数据，则进入缓存重建阶段
            R entity = dbFallback.apply(id);
            // 3.1 数据库中不存在，直接404
            if (ObjectUtil.isEmpty(entity)) {
                // 防止缓存穿透，添加空对象
                cacheNull(key);
                return null;
            }
            // 3.2 数据库中存在
            // 在redis中存储数据，并设置TTL
            setString(key, entity, time, unit);
            return entity;
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        } finally {
            lock.unlock(CACHE_REFRESH_LOCK_PREFIX + id, lockValue);
        }
    }

    /**
     * 防止缓存穿透，设置null值
     * @param key
     */
    private void cacheNull(String key) {
        long actualTTL = CACHE_THROUGH_NULL_TTL + RandomUtil.randomLong(CACHE_THROUGH_NULL_TTL / 10);
        stringRedisTemplate.opsForValue().set(key, CACHE_THROUGH_NULL_VALUE, actualTTL, TimeUnit.SECONDS);
    }

    /**
     * 从缓存中读取数据
     * 如果缓存中没有数据，返回null
     * 如果缓存中的数据是防止缓存穿透的，返回null
     * @param key
     * @return
     */
    private <T> CacheResult<T> readFromCache(String key, Class<T> tClass) {
        String cacheStr = stringRedisTemplate.opsForValue().get(key);
        if (StrUtil.isBlank(cacheStr)) {
            return new CacheResult<>(null, false, true);
        }
        if (CACHE_THROUGH_NULL_VALUE.equals(cacheStr)) {
            return new CacheResult<>(null, true, false);
        }
        T result = JSONUtil.toBean(cacheStr, tClass);
        return new CacheResult<>(result, false, false);
    }

    private <R> CacheLogicExpiryResult<R> readLogicalExpiryData(String key, Class<R> type) {
        String json = stringRedisTemplate.opsForValue().get(key);

        // 1. 彻底没数据
        if (StrUtil.isBlank(json)) {
            return new CacheLogicExpiryResult<>(null, false, false, true);
        }

        // 2. 命中了防穿透空值
        if (CACHE_THROUGH_NULL_VALUE.equals(json)) {
            return new CacheLogicExpiryResult<>(null, true, false, false);
        }

        // 3. 解析逻辑过期数据
        LogicExpireData redisData = JSONUtil.toBean(json, LogicExpireData.class);
        if (redisData == null || redisData.getExpireTime() == null) {
            // 脏数据处理，视为不存在
            return new CacheLogicExpiryResult<>(null, false, false, true);
        }

        R data = JSONUtil.toBean(JSONUtil.parseObj(redisData.getData()), type);
        boolean expired = !redisData.getExpireTime().isAfter(LocalDateTime.now());

        return new CacheLogicExpiryResult<>(data, false, expired, false);
    }

}
