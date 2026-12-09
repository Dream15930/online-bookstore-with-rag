package com.bookstore.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("order_shipping_reminders")
public class OrderShippingReminder {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long orderId;
    private LocalDateTime createdAt;
}
