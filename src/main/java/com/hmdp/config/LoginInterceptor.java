package com.hmdp.config;

import com.hmdp.utils.UserHolder;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * @description:
 * @author: Mr.Han
 * @create: 2026-04-19 22:11
 */
public class LoginInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(final HttpServletRequest request, final HttpServletResponse response, final Object handler) throws Exception {
        if (UserHolder.getUser() == null) {
            return false;
        }
        return true;
    }
}
