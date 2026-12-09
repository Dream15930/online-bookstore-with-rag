package com.bookstore.dto;

import lombok.Data;

@Data
public class PaymentCallbackRequest {
    private String merchantPaymentNo;
    private String platformPaymentNo;
    private Integer amountCents;
    private String status;
}
