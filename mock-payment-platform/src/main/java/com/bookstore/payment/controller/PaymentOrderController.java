package com.bookstore.payment.controller;

import com.bookstore.payment.dto.CreatePaymentRequest;
import com.bookstore.payment.dto.CreatePaymentResponse;
import com.bookstore.payment.entity.PaymentOrder;
import com.bookstore.payment.service.PaymentOrderService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/payments")
public class PaymentOrderController {

    private final PaymentOrderService paymentOrderService;
    private final String checkoutBaseUrl;

    public PaymentOrderController(PaymentOrderService paymentOrderService,@Value("${payment.checkout-base-url}") String checkoutBaseUrl) {
        this.paymentOrderService = paymentOrderService;
        this.checkoutBaseUrl = checkoutBaseUrl;
    }
    @PostMapping
    public ResponseEntity<CreatePaymentResponse> getPaymentOrders(@Valid @RequestBody CreatePaymentRequest request) {
        PaymentOrder response=paymentOrderService.createPayment(request.getMerchantPaymentNo(), request.getAmountCents());

        String checkoutUrl = checkoutBaseUrl + "/checkout/" + response.getCheckoutToken();

        CreatePaymentResponse responseDto = new CreatePaymentResponse(response.getPlatformPaymentNo(), response.getMerchantPaymentNo(), response.getStatus(), checkoutUrl);
        return ResponseEntity.status(201).body(responseDto);
    }
}
