package com.hmdp.utils;

import cn.hutool.core.lang.UUID;
import java.util.Collections;
import java.util.concurrent.TimeUnit;
import org.springframework.core.io.ClassPathResource;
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

    private StringRedisTemplate stringRedisTemplate;

    private final static DefaultRedisScript<Long> UNLOCK_SCRIPT;

    // 只要保证每个机器上前缀唯一就可以了
    private final static String VALUE_PREFIX = UUID.randomUUID().toString(true) + "-";

    static {
        UNLOCK_SCRIPT = new DefaultRedisScript<>();
        UNLOCK_SCRIPT.setLocation(new ClassPathResource("script/unlock.lua"));
        UNLOCK_SCRIPT.setResultType(Long.class);
    }

    public RedisLock(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }

    public String tryLock(String lockKey, long expiryTime, TimeUnit timeUnit) {
        String value = VALUE_PREFIX + Thread.currentThread().getId();
        Boolean result = stringRedisTemplate.opsForValue()
            .setIfAbsent(lockKey, value, expiryTime, timeUnit);
        return Boolean.TRUE.equals(result) ? value : null;
    }

    public void unlock(String lockKey, String value) {
        stringRedisTemplate.execute(UNLOCK_SCRIPT, Collections.singletonList(lockKey), value);
    }

}
