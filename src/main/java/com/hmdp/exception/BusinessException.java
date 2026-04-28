package com.hmdp.exception;

import lombok.Value;

/**
 * @description:
 * @author: Mr.Han
 * @create: 2026-04-27 13:06
 */
@Value
public class BusinessException extends RuntimeException {

    private final String message;

    /**
     * 重写此方法，不填充堆栈信息
     * 业务异常不需要知道代码哪一行报错，只需返回给前端信息，这能极大提高性能并节省日志空间
     */
    @Override
    public synchronized Throwable fillInStackTrace() {
        return this;
    }
}
