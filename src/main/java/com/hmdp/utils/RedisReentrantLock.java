package com.hmdp.utils;

import cn.hutool.core.lang.UUID;
import cn.hutool.core.util.RandomUtil;
import java.util.Collections;
import java.util.concurrent.TimeUnit;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

/**
 * @description:
 * @author: Mr.Han
 * @create: 2026-04-27 15:51
 */
@Component
public class RedisReentrantLock {

    private final StringRedisTemplate stringRedisTemplate;
    private static final String ID_PREFIX = UUID.randomUUID().toString(true) + "-";

    private static final DefaultRedisScript<Long> LOCK_SCRIPT;
    private static final DefaultRedisScript<Long> UNLOCK_SCRIPT;

    static {
        LOCK_SCRIPT = new DefaultRedisScript<>();
        LOCK_SCRIPT.setLocation(new ClassPathResource("script/reentrant_lock.lua"));
        LOCK_SCRIPT.setResultType(Long.class);

        UNLOCK_SCRIPT = new DefaultRedisScript<>();
        UNLOCK_SCRIPT.setLocation(new ClassPathResource("script/reentrant_unlock.lua"));
        UNLOCK_SCRIPT.setResultType(Long.class);
    }

    public RedisReentrantLock(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }

    /**
     * 可重入加锁
     * @return 线程标识 (成功) 或 null (失败)
     */
    public String lock(String lockKey, long waitTime, long expiryTime, TimeUnit timeUnit) {
        String threadValue = ID_PREFIX + Thread.currentThread().getId();
        long startTime = System.currentTimeMillis();
        while (true) {
            Long result = stringRedisTemplate.execute(
                LOCK_SCRIPT,
                Collections.singletonList(lockKey),
                threadValue,
                String.valueOf(timeUnit.toMillis(expiryTime))
            );
            if (Long.valueOf(1).equals(result)) {
                return threadValue;
            }

            // 重试
            long elapsedTime = System.currentTimeMillis() - startTime;
            if (elapsedTime >= waitTime) {
                return null;
            }

            try {
                timeUnit.sleep(50 + RandomUtil.randomLong(30));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
    }

    public String tryLock(String lockKey, long expiryTime, TimeUnit timeUnit) {
        String threadValue = ID_PREFIX + Thread.currentThread().getId();
        Long result = stringRedisTemplate.execute(
            LOCK_SCRIPT,
            Collections.singletonList(lockKey),
            threadValue,
            String.valueOf(timeUnit.toMillis(expiryTime))
        );
        return Long.valueOf(1).equals(result) ? threadValue : null;
    }

    /**
     * 可重入释放
     */
    public void unlock(String lockKey, String threadValue, long expiryTime, TimeUnit timeUnit) {
        stringRedisTemplate.execute(
            UNLOCK_SCRIPT,
            Collections.singletonList(lockKey),
            threadValue,
            String.valueOf(timeUnit.toMillis(expiryTime))
        );
    }



}
