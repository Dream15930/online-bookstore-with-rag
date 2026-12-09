package com.bookstore.payment.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("payment_callback_tasks")
public class PaymentCallbackTask {
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    private String platformPaymentNo;
    private String status;
    private Integer attemptCount;
    private LocalDateTime nextAttemptAt;
    private LocalDateTime createdAt;
    private String lastError;
}
