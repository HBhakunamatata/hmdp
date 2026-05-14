package com.hmdp.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollectionUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.entity.SeckillVoucher;
import com.hmdp.entity.VoucherOrder;
import com.hmdp.exception.BusinessException;
import com.hmdp.mapper.VoucherOrderMapper;
import com.hmdp.service.ISeckillVoucherService;
import com.hmdp.service.IVoucherOrderService;
import com.hmdp.utils.RedisWorker;
import com.hmdp.utils.UserHolder;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import javax.annotation.PostConstruct;
import javax.annotation.Resource;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.aop.framework.AopContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.connection.stream.StreamReadOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * <p>
 *  服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Service
public class VoucherOrderServiceImpl extends ServiceImpl<VoucherOrderMapper, VoucherOrder> implements IVoucherOrderService {

    private static final DefaultRedisScript<Long> REDIS_SCRIPT = new DefaultRedisScript<>();

    @Resource
    private ISeckillVoucherService seckillVoucherService;

    @Resource
    private RedisWorker redisWorker;

    @Resource
    private RedissonClient redissonClient;

    @Resource
    private TransactionTemplate transactionTemplate;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    private static final ExecutorService VOUCHER_ORDER_HANDLER = Executors.newSingleThreadExecutor();

    private static final BlockingQueue<VoucherOrder> VOUCHER_ORDER_TASK_QUEUE = new LinkedBlockingQueue<>();

    @PostConstruct
    void init() {
        REDIS_SCRIPT.setLocation(new ClassPathResource("script/seckill.lua"));
        REDIS_SCRIPT.setResultType(Long.class);
        VOUCHER_ORDER_HANDLER.submit(() -> {
            while (true) {
                VoucherOrder voucherOrder = VOUCHER_ORDER_TASK_QUEUE.take();
                Long userId = voucherOrder.getUserId();
                Long voucherId = voucherOrder.getVoucherId();
                RLock lock = redissonClient.getLock("lock:seckill:" + voucherId + ":" + userId);
                boolean isSuccess = lock.tryLock();
                if (!isSuccess) {
                    throw new BusinessException("seckill lock fail");
                }

                try {
                    // 使用 TransactionTemplate 手動控制事務邊界
                    return transactionTemplate.execute(status -> {
                        try {
                            // 直接調用，不需要代理
                            return createVoucherOrder(voucherId, userId);
                        } catch (Exception e) {
                            // 如果內部拋出異常，標記事務回滾
                            status.setRollbackOnly();
                            throw e;
                        }
                    });
                }  finally {
                    lock.unlock();
                }
            }
        });
    }

    @Override
    public Long seckill(Long voucherId) {
        return seckill_v2(voucherId);
    }

    private Long seckill_v2(Long voucherId) {
        Long userId = UserHolder.getUser().getId();
        // 执行lua脚本
        Long executeFuture = stringRedisTemplate.execute(
            REDIS_SCRIPT,
            Collections.emptyList(),
            voucherId.toString(), userId.toString());
        if (executeFuture == null) {
            throw new BusinessException("user " + userId + " cannot take part in this activity");
        }
        int futureValue = executeFuture.intValue();
        if (futureValue != 0) {
            if (futureValue == 1) {
                throw new BusinessException("voucher has not enough stock");
            }
            if (futureValue == 2) {
                throw new BusinessException("user " + userId + " cannot take part in this activity twice");
            }
        }
        // 校验通过，可以异步创建订单
        long orderId = redisWorker.nextId("order");

        VoucherOrder voucherOrder = new VoucherOrder();
        voucherOrder.setId(orderId);
        voucherOrder.setUserId(userId);
        voucherOrder.setVoucherId(voucherId);
        boolean offerSuccess = VOUCHER_ORDER_TASK_QUEUE.offer(voucherOrder);
        if (!offerSuccess) {
            throw new BusinessException("task queue is full");
        }

        return orderId;
    }


    private Long seckill_v1(Long voucherId) {
        // 查询seckill voucher详情
        SeckillVoucher voucher = seckillVoucherService.getById(voucherId);
        // 判断是否在活动期间
        LocalDateTime now = LocalDateTime.now(ZoneId.of("+8"));
        if (voucher.getBeginTime().isAfter(now) || voucher.getEndTime().isBefore(now)) {
            throw new BusinessException("voucher has been expired");
        }
        // 判断余额是否大于0
        if (voucher.getStock() <= 0) {
            throw new BusinessException("voucher has not enough stock");
        }

        Long userId = UserHolder.getUser().getId();

        RLock lock = redissonClient.getLock("lock:seckill:" + voucherId + ":" + userId);
        boolean isSuccess = lock.tryLock();
        if (!isSuccess) {
            throw new BusinessException("seckill lock fail");
        }

        try {
            // 使用 TransactionTemplate 手動控制事務邊界
            return transactionTemplate.execute(status -> {
                try {
                    // 直接調用，不需要代理
                    return createVoucherOrder(voucherId, userId);
                } catch (Exception e) {
                    // 如果內部拋出異常，標記事務回滾
                    status.setRollbackOnly();
                    throw e;
                }
            });
        }  finally {
            lock.unlock();
        }
    }

    private Long seckill_v0(Long voucherId) {
        // 查询seckill voucher详情
        SeckillVoucher voucher = seckillVoucherService.getById(voucherId);
        // 判断是否在活动期间
        LocalDateTime now = LocalDateTime.now(ZoneId.of("+8"));
        if (voucher.getBeginTime().isAfter(now) || voucher.getEndTime().isBefore(now)) {
            throw new BusinessException("voucher has been expired");
        }
        // 判断余额是否大于0
        if (voucher.getStock() <= 0) {
            throw new BusinessException("voucher has not enough stock");
        }

        Long userId = UserHolder.getUser().getId();
        synchronized (userId.toString().intern()) {
            return transactionTemplate.execute(status -> {
                try {
                    // 直接調用，不需要代理
                    return createVoucherOrder(voucherId, userId);
                } catch (Exception e) {
                    // 如果內部拋出異常，標記事務回滾
                    status.setRollbackOnly();
                    throw e;
                }
            });
        }
    }


    @Override
    public long createVoucherOrder(long voucherId, long userId) {
        // 保证一人一单
        LambdaQueryWrapper<VoucherOrder> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(VoucherOrder::getVoucherId, voucherId);
        queryWrapper.eq(VoucherOrder::getUserId, userId);
        List<VoucherOrder> list = this.list(queryWrapper);
        if (!list.isEmpty()) {
            throw new BusinessException("voucher has been sold by user");
        }

        // 减少库存，创建订单
        UpdateWrapper<SeckillVoucher> updateWrapper = new UpdateWrapper<>();
        updateWrapper.setSql("stock = stock - 1");
        updateWrapper.eq("voucher_id", voucherId);
        updateWrapper.gt("stock", 0);
        boolean updated = seckillVoucherService.update(updateWrapper);

        if (!updated) {
            throw new BusinessException("voucher has not enough stock");
        }

        long orderId = redisWorker.nextId("order");
        VoucherOrder voucherOrder = new VoucherOrder();
        voucherOrder.setId(orderId);
        voucherOrder.setVoucherId(voucherId);
        voucherOrder.setUserId(userId);
        save(voucherOrder);

        return orderId;
    }



    void init1() {
        REDIS_SCRIPT.setLocation(new ClassPathResource("script/seckill.lua"));
        REDIS_SCRIPT.setResultType(Long.class);

        VOUCHER_ORDER_HANDLER.submit(() -> {
            String group = "g1";
            String consumer = "c1";
            String queueName = "stream.orders";

            while (true) {
                try {
                    // 1. 优先读取 Pending-list (未确认的死信消息)
                    List<MapRecord<String, Object, Object>> list = stringRedisTemplate.opsForStream().read(
                        Consumer.from(group, consumer),
                        StreamReadOptions.empty().count(1), // 读取 PEL 无需设置 block 阻塞时间
                        StreamOffset.create(queueName, ReadOffset.from("0"))
                    );

                    // 2. 如果 PEL 为空，说明历史积压已处理完毕，切换为阻塞读取新消息
                    if (CollectionUtil.isEmpty(list)) {
                        list = stringRedisTemplate.opsForStream().read(
                            Consumer.from(group, consumer),
                            StreamReadOptions.empty().count(1).block(Duration.ofSeconds(2)),
                            StreamOffset.create(queueName, ReadOffset.lastConsumed()) // ">"
                        );
                        if (CollectionUtil.isEmpty(list)) {
                            continue;
                        }
                    }

                    // 3. 统一的代码解析与业务处理逻辑
                    MapRecord<String, Object, Object> record = list.get(0);
                    Map<Object, Object> value = record.getValue();
                    VoucherOrder voucherOrder = BeanUtil.fillBeanWithMap(value, new VoucherOrder(), true);

                    // 业务消费
                    handleVoucherOrder(voucherOrder);

                    // 4. 消费成功，统一进行 ACK 确认
                    stringRedisTemplate.opsForStream().acknowledge(queueName, group, record.getId());

                } catch (Exception e) {
                    // 5. 任何一环报错（包括 DB 挂掉或数据损坏），统一在此安全拦截
                    log.error("秒杀订单队列消费异常: ", e);
                    try {
                        // 发生异常时强制休眠 1 秒，防止遭遇死信或数据库故障时 CPU 暴涨空转
                        Thread.sleep(1000);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break; // 线程被中断时安全退出主循环
                    }
                }
            }
        });
    }

    private void handleVoucherOrder(VoucherOrder voucherOrder) {
        Long userId = voucherOrder.getUserId();
        Long voucherId = voucherOrder.getVoucherId();
        RLock lock = redissonClient.getLock("lock:seckill:" + voucherId + ":" + userId);
        boolean isSuccess = lock.tryLock();
        if (!isSuccess) {
            throw new BusinessException("seckill lock fail");
        }

        try {
            // 使用 TransactionTemplate 手動控制事務邊界
            transactionTemplate.execute(status -> {
                try {
                    // 直接調用，不需要代理
                    return createVoucherOrder(voucherId, userId);
                } catch (Exception e) {
                    // 如果內部拋出異常，標記事務回滾
                    status.setRollbackOnly();
                    throw e;
                }
            });
        } finally {
            lock.unlock();
        }
    }
}
