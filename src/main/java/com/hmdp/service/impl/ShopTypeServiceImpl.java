package com.hmdp.service.impl;

import static com.hmdp.utils.RedisConstants.SHOP_TYPE_LIST_KEY;

import cn.hutool.core.collection.CollectionUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.entity.ShopType;
import com.hmdp.mapper.ShopTypeMapper;
import com.hmdp.service.IShopTypeService;
import java.util.List;
import java.util.stream.Collectors;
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
public class ShopTypeServiceImpl extends ServiceImpl<ShopTypeMapper, ShopType> implements IShopTypeService {



    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Override
    public List<ShopType> queryTypeList() {
        List<String> range = stringRedisTemplate.opsForList().range(SHOP_TYPE_LIST_KEY, 0, -1);
        if (CollectionUtil.isNotEmpty(range)) {
            return range.stream().map(i -> JSONUtil.toBean(i, ShopType.class))
                .collect(Collectors.toList());
        }
        List<ShopType> typeList = query().orderByAsc("sort").list();
        List<String> collect = typeList.stream()
            .map(JSONUtil::toJsonStr).collect(Collectors.toList());
        if (CollectionUtil.isNotEmpty(collect)) {
            log.debug("collect size : " + collect.size());
            stringRedisTemplate.opsForList().leftPushAll(SHOP_TYPE_LIST_KEY, collect);
        }
        return typeList;
    }
}
