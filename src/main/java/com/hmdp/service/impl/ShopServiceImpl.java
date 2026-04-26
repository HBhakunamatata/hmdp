package com.hmdp.service.impl;

import static com.hmdp.utils.RedisConstants.ENTITY_CACHE_KEY_PREFIX;
import static com.hmdp.utils.RedisConstants.ENTITY_CACHE_TTL;
import static com.hmdp.utils.RedisConstants.LOGIC_EXPIRE_LOGIC_TTL;
import static com.hmdp.utils.RedisConstants.LOGIC_EXPIRE_PHYSICAL_TTL;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.entity.Shop;
import com.hmdp.mapper.ShopMapper;
import com.hmdp.service.IShopService;
import com.hmdp.utils.CacheUtil;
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

    @Resource
    private CacheUtil cacheUtil;

    @Override
    public Shop queryById(long id) {
//        return cacheUtil.getByIdWithMutex(ENTITY_CACHE_KEY_PREFIX, id, Shop.class, this::getById, ENTITY_CACHE_TTL, TimeUnit.SECONDS, CACHE_REFRESH_LOCK_PREFIX);
        return cacheUtil.getByIdWithLogicalExpiry(ENTITY_CACHE_KEY_PREFIX, id, Shop.class, this::getById, LOGIC_EXPIRE_LOGIC_TTL, TimeUnit.SECONDS);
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
        if (Boolean.TRUE.equals(stringRedisTemplate.hasKey(ENTITY_CACHE_KEY_PREFIX + shop.getId()))) {
            stringRedisTemplate.delete(ENTITY_CACHE_KEY_PREFIX + shop.getId());
        }
    }

    @Override
    public void addHotShop(long id) {
        Shop shop = getById(id);
        if (shop == null) {
            throw new RuntimeException("shop not found");
        }
        cacheUtil.setStringWithLogicalExpire(ENTITY_CACHE_KEY_PREFIX + id, shop, LOGIC_EXPIRE_PHYSICAL_TTL, TimeUnit.SECONDS);
    }
}
