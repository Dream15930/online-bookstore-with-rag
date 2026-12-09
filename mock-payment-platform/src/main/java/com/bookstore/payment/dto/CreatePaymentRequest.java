package com.bookstore.payment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CreatePaymentRequest {
    @NotBlank(message = "Merchant payment number cannot be blank")
    @Size(max = 64)
    private String merchantPaymentNo;

    @NotNull(message = "Amount cannot be null")
    @Positive(message = "Amount must be positive")
    private Integer amountCents;
}
