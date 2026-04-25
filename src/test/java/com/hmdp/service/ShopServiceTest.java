package com.hmdp.service;

import javax.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * @description:
 * @author: Mr.Han
 * @create: 2026-04-23 15:44
 */
@SpringBootTest
public class ShopServiceTest {
    @Resource
    private IShopService shopService;

    @Test
    public void testAddHotData() {
        shopService.addHotShop(1L);
    }
}
