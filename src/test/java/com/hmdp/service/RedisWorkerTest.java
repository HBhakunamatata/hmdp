package com.hmdp.service;

import cn.hutool.core.collection.ConcurrentHashSet;
import com.hmdp.utils.RedisWorker;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.annotation.Resource;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * @description:
 * @author: Mr.Han
 * @create: 2026-04-26 14:58
 */
@SpringBootTest
public class RedisWorkerTest {

    private ExecutorService executorService = Executors.newFixedThreadPool(300);

    private CountDownLatch countDownLatch = new CountDownLatch(300);

    @Resource
    private RedisWorker redisWorker;

    private String PREFIX = "order";

    private ConcurrentHashSet<Long> set = new ConcurrentHashSet<>();

    @Test
    public void testGenerateId() throws InterruptedException {
        Runnable task = () -> {
            for (int i = 0; i < 100; i++) {
                set.add(redisWorker.nextId(PREFIX));
            }
            countDownLatch.countDown();
        };

        for (int i = 0; i < 300; i++) {
            executorService.submit(task);
        }

        countDownLatch.await();

        Assertions.assertEquals(30000, set.size());
    }

}
