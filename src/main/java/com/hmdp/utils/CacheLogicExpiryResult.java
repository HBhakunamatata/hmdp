package com.hmdp.utils;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class CacheLogicExpiryResult<R> {
    // 解析出的业务数据
    private R data;
    // 是否命中了防穿透的空值
    private boolean isNull;
    // 是否逻辑过期
    private boolean isExpired;
    // 是否缓存彻底不存在（Blank）
    private boolean isEmpty;
}