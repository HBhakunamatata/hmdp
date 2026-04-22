package com.hmdp.service.impl;

import cn.hutool.core.util.RandomUtil;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.dto.LoginFormDTO;
import com.hmdp.dto.UserDTO;
import com.hmdp.entity.User;
import com.hmdp.mapper.UserMapper;
import com.hmdp.service.IUserService;
import com.hmdp.utils.RegexUtils;
import java.util.Optional;
import javax.servlet.http.HttpSession;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * <p>
 * 服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Slf4j
@Service
public class UserServiceSessionImpl extends ServiceImpl<UserMapper, User> implements IUserService {

    private final UserMapper userMapper;
    private final static String SESSION_CODE = "code";
    private final static String SESSION_USER = "user";

    public UserServiceSessionImpl(UserMapper userMapper) {
        this.userMapper = userMapper;
    }

    @Override
    public String sendCode(HttpSession session, String phone) {
        // 判断是否符合手机号
        if (!RegexUtils.isPhoneInvalid(phone)) {
            throw new RuntimeException("invalid phone number");
        }
        // 生产随机校验码
        String result = RandomUtil.randomNumbers(6);
        // 发送手机校验码
        log.error("send phone code {} successfully", result);
        // 存入session
        session.setAttribute(SESSION_CODE, result);
        return result;
    }

    @Override
    public String login(LoginFormDTO loginForm, HttpSession session) {
        // 校验手机号
        if (!RegexUtils.isPhoneInvalid(loginForm.getPhone())) {
            throw new RuntimeException("invalid phone number");
        }
        // 校验验证码
        String code = (String) session.getAttribute(SESSION_CODE);
        // 不一致 报错
        if (code == null || !code.equals(loginForm.getCode())) {
            throw new RuntimeException("invalid code");
        }
        // 一致，获取用户信息
        Optional<UserDTO> optional = lambdaQuery()
            .eq(User::getPhone, loginForm.getPhone()).oneOpt().map(UserDTO::new);
        // 不存在用户信息：创建用户并存入数据库
        UserDTO userDTO;
        if (!optional.isPresent()) {
            User newUser = User.createUserWithPhone(loginForm.getPhone());
            save(newUser);
            userDTO = new UserDTO(newUser);
        } else {
            userDTO = optional.get();
        }
        // 用户信息存入session
        session.setAttribute(SESSION_USER, userDTO);
        return null;
    }

}
