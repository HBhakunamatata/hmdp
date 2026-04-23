package com.hmdp.service.impl;

import static com.hmdp.utils.RedisConstants.SHOP_CACHE_KEY;
import static com.hmdp.utils.RedisConstants.SHOP_CACHE_TTL;
import static com.hmdp.utils.RedisConstants.SHOP_NULL_TTL;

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
import org.springframework.transaction.annotation.Transactional;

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



    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Override
    public Shop queryById(long id) {
        String key = SHOP_CACHE_KEY + id;
        // 1.在redis中查询
        Map<Object, Object> entries =
            stringRedisTemplate.opsForHash().entries(key);
        // redis中存在，直接返回
        if (!entries.isEmpty()) {
            Shop shop = BeanUtil.fillBeanWithMap(entries, new Shop(), false);
            stringRedisTemplate.expire(key, SHOP_CACHE_TTL, TimeUnit.SECONDS);
            return shop;
        }
        // redis中缓存的是不是空数值
        if (entries.get("isValid").equals("false")) {
            return null;
        }

        // redis中不存在，使用前往数据库查询
        Shop shop = getById(id);
        // 数据库中不存在，直接404
        if (ObjectUtil.isEmpty(shop)) {
            // 防止缓存穿透，添加空对象
            stringRedisTemplate.opsForHash().put(key, "isValid", "false");
            stringRedisTemplate.expire(key, SHOP_NULL_TTL, TimeUnit.SECONDS);
            throw new RuntimeException("shop not found");
        }
        // 数据库中存在
        // 2.在redis中存储数据，并刷新TTL
        Map<String, Object> map = BeanUtil.beanToMap(shop, new LinkedHashMap<>(),
            CopyOptions.create()
                .setIgnoreNullValue(true)
                .setFieldValueEditor((fieldName, fieldValue) -> ObjectUtil.isEmpty(fieldValue) ? "" : fieldValue.toString()));
        stringRedisTemplate.opsForHash().putAll(key, map);
        stringRedisTemplate.expire(key, SHOP_CACHE_TTL, TimeUnit.SECONDS);
        return shop;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(Shop shop) {
        if (shop.getId() == null) {
            throw new RuntimeException("shop id cannot be null");
        }
        // 先更新数据库
        updateById(shop);
        // 再删除缓存
        if (Boolean.TRUE.equals(stringRedisTemplate.hasKey(SHOP_CACHE_KEY + shop.getId()))) {
            stringRedisTemplate.delete(SHOP_CACHE_KEY + shop.getId());
        }
    }
}
