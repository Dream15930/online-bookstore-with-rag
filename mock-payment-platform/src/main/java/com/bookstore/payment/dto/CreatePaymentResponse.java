package com.bookstore.payment.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class CreatePaymentResponse {
    private String platformPaymentNo;
    private String merchantPaymentNo;
    private String status;
    private String checkoutUrl;
}
