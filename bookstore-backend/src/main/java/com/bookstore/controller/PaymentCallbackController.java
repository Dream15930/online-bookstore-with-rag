package com.bookstore.controller;

import com.bookstore.dto.PaymentCallbackRequest;
import com.bookstore.security.PaymentCallbackVerifier;
import com.bookstore.service.OrderPaymentService;
import com.bookstore.util.Result;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;

@RestController
@Slf4j
public class PaymentCallbackController {
    private final PaymentCallbackVerifier paymentCallbackVerifier;
    private final ObjectMapper objectMapper;
    private final OrderPaymentService orderPaymentService;

    public PaymentCallbackController(PaymentCallbackVerifier paymentCallbackVerifier,
                                     ObjectMapper objectMapper,
                                     OrderPaymentService orderPaymentService) {
        this.paymentCallbackVerifier = paymentCallbackVerifier;
        this.objectMapper = objectMapper;
        this.orderPaymentService = orderPaymentService;

    }

    @PostMapping("/api/payment-callbacks/mock")
    public ResponseEntity<Void> handlePaymentCallback(@RequestHeader(value = "X-Payment-Timestamp", required = false) String timestamp,
                                                      @RequestHeader(value = "X-Payment-Signature", required = false) String signature,
                                                      @RequestBody byte[] rawBody) {
        if (!paymentCallbackVerifier.verify(timestamp, signature, rawBody)) {
            return ResponseEntity.status(403).build();
        }

        PaymentCallbackRequest callback;
        try {
            callback = objectMapper.readValue(rawBody, PaymentCallbackRequest.class);
        } catch (IOException e) {
            return ResponseEntity.badRequest().build();
        }

        if (callback == null
                || !StringUtils.hasText(callback.getMerchantPaymentNo())
                || !StringUtils.hasText(callback.getPlatformPaymentNo())
                || callback.getAmountCents() == null
                || callback.getAmountCents() <= 0) {
            return ResponseEntity.badRequest().build();
        }

        if ("SUCCEEDED".equals(callback.getStatus())) {
            try {
                orderPaymentService.confirmPayment(
                        callback.getMerchantPaymentNo(),
                        callback.getPlatformPaymentNo(),
                        callback.getAmountCents()
                );
            } catch (RuntimeException e) {
                log.error("处理支付回调失败，商户支付单号={}", callback.getMerchantPaymentNo(), e);
                return ResponseEntity.internalServerError().build();
            }
        } else if ("FAILED".equals(callback.getStatus())){
            try {
                orderPaymentService.confirmFailure(
                        callback.getMerchantPaymentNo(),
                        callback.getPlatformPaymentNo(),
                        callback.getAmountCents()
                );
            } catch (RuntimeException e) {
                log.error("处理支付回调失败，商户支付单号={}", callback.getMerchantPaymentNo(), e);
                return ResponseEntity.internalServerError().build();
            }
        } else {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.noContent().build();
    }
}
