package com.hmdp.utils;

public class RedisConstants {

    public final static String LOGIN_CODE_KEY = "hmdp:user:login:code:";
    public final static long LOGIN_CODE_TTL = 30;
    public final static String LOGIN_TOKEN_KEY = "hmdp:user:login:token:";
    public final static long LOGIN_TOKEN_TTL = 30 * 60;

    public final static String SHOP_TYPE_LIST_KEY = "hmdp:shopType:list";
    public final static long SHOP_TYPE_LIST_TTL = -1;

    /**
     * 实体缓存：1小时
     */
    public static final String ENTITY_CACHE_KEY_PREFIX = "hmdp:shop:cache:";
    public static final long ENTITY_CACHE_TTL = 60 * 60;

    /**
     * 空值：防止缓存穿透
     * 120s 防止库中新增数据后长期不可见
     */
    public static final String CACHE_THROUGH_NULL_VALUE = "NULL";
    public static final long CACHE_THROUGH_NULL_TTL = 60 * 2;

    /**
     * 更新缓存的锁
     */
    public static final String CACHE_REFRESH_LOCK_PREFIX = "hmdp:shop:lock:";
    public static final long CACHE_REFRESH_LOCK_TTL = 8;

    /**
     * 逻辑过期设置
     * P-TTL 1小时
     * L-TTL 30分钟
     */
    public static final long LOGIC_EXPIRE_PHYSICAL_TTL = 60 * 60;
    public static final long LOGIC_EXPIRE_LOGIC_TTL = 30 * 60;

    /**
     * 秒杀优惠劵的库存
     */
    public static final String SECKILL_VOUCHER_STOCK_KEY = "hmdp:seckill:stock:";

}
