package com.bookstore.entity;


import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("order_payments")
public class OrderPayment {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long orderId;
    private String merchantPaymentNo;
    private String platformPaymentNo;
    private String checkoutUrl;
    private Integer amountCents;
//  支付订单状态：CREATING,PENDING,SUCCEEDED,FAILED,CLOSED
    private String status;
    private LocalDateTime createdAt;
}
