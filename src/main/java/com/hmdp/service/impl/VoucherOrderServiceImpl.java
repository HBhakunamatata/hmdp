package com.hmdp.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.entity.SeckillVoucher;
import com.hmdp.entity.VoucherOrder;
import com.hmdp.exception.BusinessException;
import com.hmdp.mapper.VoucherMapper;
import com.hmdp.mapper.VoucherOrderMapper;
import com.hmdp.service.ISeckillVoucherService;
import com.hmdp.service.IVoucherOrderService;
import com.hmdp.utils.RedisWorker;
import com.hmdp.utils.UserHolder;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import javax.annotation.Resource;
import org.springframework.aop.framework.AopContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.yaml.snakeyaml.DumperOptions.ScalarStyle;

/**
 * <p>
 *  服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Service
public class VoucherOrderServiceImpl extends ServiceImpl<VoucherOrderMapper, VoucherOrder> implements IVoucherOrderService {

    @Resource
    private ISeckillVoucherService seckillVoucherService;

    @Resource
    private RedisWorker redisWorker;

    @Override
    public Long seckill(Long voucherId) {
        // 查询seckill voucher详情
        SeckillVoucher voucher = seckillVoucherService.getById(voucherId);
        // 判断是否在活动期间
        LocalDateTime now = LocalDateTime.now(ZoneId.of("+8"));
        if (voucher.getBeginTime().isAfter(now) || voucher.getEndTime().isBefore(now)) {
            throw new BusinessException("voucher has been expired");
        }
        // 判断余额是否大于0
        if (voucher.getStock() <= 0) {
            throw new BusinessException("voucher has not enough stock");
        }

        Long userId = UserHolder.getUser().getId();
        synchronized (userId.toString().intern()) {
            IVoucherOrderService proxy = (IVoucherOrderService) AopContext.currentProxy();
            proxy.createVoucherOrder(voucherId, userId);
        }
        return voucherId;

    }

    @Override
    @Transactional
    public void createVoucherOrder(long voucherId, long userId) {
        // 保证一人一单
        LambdaQueryWrapper<VoucherOrder> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(VoucherOrder::getVoucherId, voucherId);
        queryWrapper.eq(VoucherOrder::getUserId, userId);
        List<VoucherOrder> list = this.list(queryWrapper);
        if (!list.isEmpty()) {
            throw new BusinessException("voucher has been sold by user");
        }

        // 减少库存，创建订单
        UpdateWrapper<SeckillVoucher> updateWrapper = new UpdateWrapper<>();
        updateWrapper.setSql("stock = stock - 1");
        updateWrapper.eq("voucher_id", voucherId);
        updateWrapper.gt("stock", 0);
        boolean updated = seckillVoucherService.update(updateWrapper);

        if (!updated) {
            throw new BusinessException("voucher has not enough stock");
        }

        VoucherOrder voucherOrder = new VoucherOrder();
        voucherOrder.setId(redisWorker.nextId("order"));
        voucherOrder.setVoucherId(voucherId);
        voucherOrder.setUserId(userId);
        save(voucherOrder);
    }
}
