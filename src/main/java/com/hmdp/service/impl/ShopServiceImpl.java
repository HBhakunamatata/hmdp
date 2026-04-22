package com.hmdp.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.bean.copier.CopyOptions;
import cn.hutool.core.util.ObjectUtil;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.entity.Shop;
import com.hmdp.mapper.ShopMapper;
import com.hmdp.service.IShopService;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import javax.annotation.Resource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * <p>
 *  服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Service
public class ShopServiceImpl extends ServiceImpl<ShopMapper, Shop> implements IShopService {

    public static final String SHOP_CACHE_KEY = "hmdp:shop:cache:";
    public static final long SHOP_CACHE_TTL = 60 * 2;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Override
    public Shop queryById(long id) {
        // 1.在redis中查询
        Map<Object, Object> entries =
            stringRedisTemplate.opsForHash().entries(SHOP_CACHE_KEY + id);
        // redis中存在，直接返回
        if (!entries.isEmpty()) {
            Shop shop = BeanUtil.fillBeanWithMap(entries, new Shop(), false);
            stringRedisTemplate.expire(SHOP_CACHE_KEY + id, SHOP_CACHE_TTL, TimeUnit.SECONDS);
            return shop;
        }
        // redis中不存在，使用前往数据库查询
        Shop shop = getById(id);
        // 数据库中不存在，直接404
        if (ObjectUtil.isEmpty(shop)) {
            throw new RuntimeException("shop not found");
        }
        // 数据库中存在
        // 2.在redis中存储数据，并刷新TTL
        Map<String, Object> map = BeanUtil.beanToMap(shop, new LinkedHashMap<>(),
            CopyOptions.create()
                .setIgnoreNullValue(true)
                .setFieldValueEditor((fieldName, fieldValue) -> ObjectUtil.isEmpty(fieldValue) ? "" : fieldValue.toString()));
        stringRedisTemplate.opsForHash().putAll(SHOP_CACHE_KEY + id, map);
        stringRedisTemplate.expire(SHOP_CACHE_KEY + id, SHOP_CACHE_TTL, TimeUnit.SECONDS);
        return shop;
    }
}
