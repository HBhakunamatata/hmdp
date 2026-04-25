package com.hmdp.utils;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * @description:
 * @author: Mr.Han
 * @create: 2026-04-24 14:17
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CacheResult <T> {

    private T data;
    // 防止缓存穿透，设置的null值
    private boolean isNull;
    private boolean isEmpty;

}
