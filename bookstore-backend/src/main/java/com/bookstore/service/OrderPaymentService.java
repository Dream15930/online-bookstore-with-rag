package com.bookstore.service;

import com.bookstore.entity.OrderPayment;

public interface OrderPaymentService {
    OrderPayment createAttempt(Long orderId, Long userId);
    String startPayment(Long orderId, Long userId);
    void confirmPayment(String merchantPaymentNo, String platformPaymentNo, int amountCents);
    void confirmFailure(String merchantPaymentNo, String platformPaymentNo, int amountCents);
}
