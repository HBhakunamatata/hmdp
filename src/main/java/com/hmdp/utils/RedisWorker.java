package com.hmdp.utils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * @description:
 * @author: Mr.Han
 * @create: 2026-04-26 14:42
 */
@Component
public class RedisWorker {

    private static final int COUNT_BITS = 32;

    private static final long START_TIME = 946656000L;

    private StringRedisTemplate stringRedisTemplate;

    public RedisWorker(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }

    public long nextId(String keyPrefix) {
        String key = "icr:" + keyPrefix + ":" + dataOfToday();
        long timeStamp = getTimeStamp();
        long count = stringRedisTemplate.opsForValue().increment(key);
        return timeStamp << COUNT_BITS | count;
    }

    private long getTimeStamp() {
        LocalDateTime now = LocalDateTime.now(ZoneId.of("Asia/Shanghai"));
        return now.toEpochSecond(ZoneOffset.of("+8")) - START_TIME;
    }

    private String dataOfToday() {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        return DateTimeFormatter.ofPattern("yyyy:MM:dd").format(today);
    }


    public static void main(String[] args) {
        LocalDateTime startTime = LocalDateTime.of(2000, 1, 1, 0, 0, 0);
        System.out.println(startTime.toEpochSecond(ZoneOffset.of("+8")));
    }

}
