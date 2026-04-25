package com.hmdp.service.impl;

import static com.hmdp.utils.RedisConstants.LOGIN_CODE_KEY;
import static com.hmdp.utils.RedisConstants.LOGIN_CODE_TTL;
import static com.hmdp.utils.RedisConstants.LOGIN_TOKEN_KEY;
import static com.hmdp.utils.RedisConstants.LOGIN_TOKEN_TTL;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.bean.copier.CopyOptions;
import cn.hutool.core.lang.UUID;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.RandomUtil;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.dto.LoginFormDTO;
import com.hmdp.dto.UserDTO;
import com.hmdp.entity.User;
import com.hmdp.mapper.UserMapper;
import com.hmdp.service.IUserService;
import com.hmdp.utils.RegexUtils;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import javax.annotation.Resource;
import javax.servlet.http.HttpSession;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * <p>
 * 服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Primary
@Slf4j
@Service
public class UserServiceRedisImpl extends ServiceImpl<UserMapper, User> implements IUserService {

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Override
    public String sendCode(HttpSession session, String phone) {
        // 判断是否符合手机号
        if (!RegexUtils.isPhoneInvalid(phone)) {
            throw new RuntimeException("invalid phone number");
        }
        // 生产随机校验码
        String result = RandomUtil.randomNumbers(6);
        // 发送手机校验码
        log.debug("send phone code {} successfully", result);
        // 存入redis
        stringRedisTemplate.opsForValue().set(LOGIN_CODE_KEY + phone, result, LOGIN_CODE_TTL, TimeUnit.SECONDS);
        return result;
    }

    @Override
    public String login(LoginFormDTO loginForm, HttpSession session) {
        // 校验手机号
        if (!RegexUtils.isPhoneInvalid(loginForm.getPhone())) {
            throw new RuntimeException("invalid phone number");
        }
        // 从redis中获取并校验验证码
        String code = stringRedisTemplate.opsForValue().get(LOGIN_CODE_KEY + loginForm.getPhone());
        // 不一致 报错
        if (code == null || !code.equals(loginForm.getCode())) {
            throw new RuntimeException("invalid code");
        }
        // 一致，获取用户信息
        User user = lambdaQuery().eq(User::getPhone, loginForm.getPhone()).one();
        // 不存在用户信息：创建用户并存入数据库
        if (user == null) {
            user = User.createUserWithPhone(loginForm.getPhone());
            save(user);
        }
        UserDTO userDTO = new UserDTO(user);
        // 用户信息以hash形式存入redis token --> UserDTO
        String token = UUID.randomUUID().toString(true);
        Map<String, Object> map = BeanUtil.beanToMap(userDTO, new LinkedHashMap<>(),
            CopyOptions.create()
                .setIgnoreNullValue(true)
                .setFieldValueEditor((fieldName, fieldValue) -> ObjectUtil.isEmpty(fieldValue) ? "" : fieldValue.toString()));
        stringRedisTemplate.opsForHash().putAll(LOGIN_TOKEN_KEY + token, map);
        stringRedisTemplate.expire(LOGIN_TOKEN_KEY + token, LOGIN_TOKEN_TTL, TimeUnit.SECONDS);
        // 返回token
        return token;
    }

}
