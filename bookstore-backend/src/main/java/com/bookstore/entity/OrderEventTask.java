package com.bookstore.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("order_event_tasks")
public class OrderEventTask {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long orderId;
    private String eventType;
    private String payload;
    private String status;
    private int attemptCount;
    private LocalDateTime nextAttemptAt;
    private LocalDateTime createdAt;
}
