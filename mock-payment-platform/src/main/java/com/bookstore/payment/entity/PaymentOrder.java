package com.bookstore.payment.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import lombok.Data;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@Data
@TableName("payment_orders")
public class PaymentOrder {
    @TableId(value = "platform_payment_no", type = IdType.INPUT)
    private String platformPaymentNo;
    private String merchantPaymentNo;
    private Integer amountCents;
//  支付单状态：PENDING,SUCCEEDED
    private String status;
    private LocalDateTime createdAt;
    private LocalDateTime paidAt;
    private String checkoutToken;
}
