package com.hmdp.utils;

import cn.hutool.core.lang.UUID;
import java.util.Collections;
import java.util.concurrent.TimeUnit;
import javax.annotation.Resource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

/**
 * @description:
 * @author: Mr.Han
 * @create: 2026-04-23 12:35
 */
@Component
public class RedisLock {

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    public RedisLock(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }

    public String tryLock(String lockKey, long expiryTime, TimeUnit timeUnit) {
        String value = UUID.randomUUID().toString(true);
        Boolean result = stringRedisTemplate.opsForValue()
            .setIfAbsent(lockKey, value, expiryTime, timeUnit);
        return Boolean.TRUE.equals(result) ? value : null;
    }

    public void unlock(String lockKey, String value) {
        String script = "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end";
        stringRedisTemplate.execute(new DefaultRedisScript<>(script, Long.class), Collections.singletonList(lockKey), value);
    }

}
