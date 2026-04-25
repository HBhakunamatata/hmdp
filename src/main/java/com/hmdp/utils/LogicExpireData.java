package com.hmdp.utils;

import java.time.LocalDateTime;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * @description:
 * @author: Mr.Han
 * @create: 2026-04-23 15:36
 */
@Data
@NoArgsConstructor
public class LogicExpireData {

    private LocalDateTime expireTime;
    private Object data;

    public LogicExpireData(LocalDateTime expireTime, Object data) {
        this.expireTime = expireTime;
        this.data = data;
    }

}
