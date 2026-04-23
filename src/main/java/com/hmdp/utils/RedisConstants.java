package com.hmdp.utils;

public class RedisConstants {

    public final static String LOGIN_CODE_KEY = "hmdp:user:login:code:";
    public final static long LOGIN_CODE_TTL = 30;
    public final static String LOGIN_TOKEN_KEY = "hmdp:user:login:token:";
    public final static long LOGIN_TOKEN_TTL = 30 * 60;

    public static final String SHOP_CACHE_KEY = "hmdp:shop:cache:";
    public static final long SHOP_CACHE_TTL = 60 * 2;

    public static final long SHOP_NULL_TTL = 60;

    public final static String SHOP_TYPE_LIST_KEY = "hmdp:shopType:list";
    public final static long SHOP_TYPE_LIST_TTL = -1;

    public static final Long CACHE_NULL_TTL = 2L;

    public static final Long CACHE_SHOP_TTL = 30L;
    public static final String CACHE_SHOP_KEY = "cache:shop:";

    public static final String LOCK_SHOP_KEY = "lock:shop:";
    public static final Long LOCK_SHOP_TTL = 10L;

    public static final String SECKILL_STOCK_KEY = "seckill:stock:";
    public static final String BLOG_LIKED_KEY = "blog:liked:";
    public static final String FEED_KEY = "feed:";
    public static final String SHOP_GEO_KEY = "shop:geo:";
    public static final String USER_SIGN_KEY = "sign:";
}
