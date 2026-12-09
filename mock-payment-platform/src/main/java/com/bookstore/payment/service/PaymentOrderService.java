package com.bookstore.payment.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.bookstore.payment.entity.PaymentCallbackTask;
import com.bookstore.payment.entity.PaymentOrder;
import com.bookstore.payment.mapper.PaymentCallbackTaskMapper;
import com.bookstore.payment.mapper.PaymentOrderMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.dao.DuplicateKeyException;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Objects;
import java.util.UUID;

@Service
public class PaymentOrderService {

    private final PaymentOrderMapper paymentOrderMapper;
    private final PaymentCallbackTaskMapper paymentCallbackTaskMapper;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    public PaymentOrderService(PaymentOrderMapper paymentOrderMapper, PaymentCallbackTaskMapper paymentCallbackTaskMapper) {
        this.paymentOrderMapper = paymentOrderMapper;
        this.paymentCallbackTaskMapper = paymentCallbackTaskMapper;
    }

    public PaymentOrder createPayment(String merchantPaymentNo, Integer amountCents) {
        PaymentOrder existing = findByMerchantPaymentNo(merchantPaymentNo);
        if (existing != null) {
            return reusePayment(existing, amountCents);
        }

        PaymentOrder paymentOrder = new PaymentOrder();
        paymentOrder.setMerchantPaymentNo(merchantPaymentNo);
        paymentOrder.setAmountCents(amountCents);
        paymentOrder.setPlatformPaymentNo(UUID.randomUUID().toString());
        paymentOrder.setStatus("PENDING");
        paymentOrder.setCheckoutToken(generateCheckoutToken());

        try {
            paymentOrderMapper.insert(paymentOrder);
            return paymentOrder;
        } catch (DuplicateKeyException e) {
            // 两个请求可能同时查不到记录，另一边先插入成功。
            PaymentOrder createdByOtherRequest = findByMerchantPaymentNo(merchantPaymentNo);
            if (createdByOtherRequest == null) {
                throw e;
            }
            return reusePayment(createdByOtherRequest, amountCents);
        }
    }

    private PaymentOrder findByMerchantPaymentNo(String merchantPaymentNo) {
        LambdaQueryWrapper<PaymentOrder> query = new LambdaQueryWrapper<>();
        query.eq(PaymentOrder::getMerchantPaymentNo, merchantPaymentNo);
        return paymentOrderMapper.selectOne(query);
    }

    private PaymentOrder reusePayment(PaymentOrder existing, Integer amountCents) {
        if (!Objects.equals(existing.getAmountCents(), amountCents)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "同一商户支付单号的金额不一致");
        }

        if (existing.getCheckoutToken() != null) {
            return existing;
        }

        // 兼容加 checkout_token 字段之前创建的支付单。
        LambdaUpdateWrapper<PaymentOrder> update = new LambdaUpdateWrapper<>();
        update.eq(PaymentOrder::getPlatformPaymentNo, existing.getPlatformPaymentNo())
                .isNull(PaymentOrder::getCheckoutToken)
                .set(PaymentOrder::getCheckoutToken, generateCheckoutToken());
        paymentOrderMapper.update(null, update);
        return paymentOrderMapper.selectById(existing.getPlatformPaymentNo());
    }

    private String generateCheckoutToken() {
        byte[] tokenBytes = new byte[32];
        SECURE_RANDOM.nextBytes(tokenBytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
    }


    public PaymentOrder findByCheckoutToken(String token) {
        LambdaQueryWrapper<PaymentOrder> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(PaymentOrder::getCheckoutToken, token);
        return paymentOrderMapper.selectOne(queryWrapper);
    }

    @Transactional
    public boolean markSucceeded(String token) {
        LambdaUpdateWrapper<PaymentOrder> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(PaymentOrder::getCheckoutToken, token)
                .eq(PaymentOrder::getStatus, "PENDING")
                .setSql("paid_at = CURRENT_TIMESTAMP")
                .set(PaymentOrder::getStatus, "SUCCEEDED");
        int updatedRows = paymentOrderMapper.update(null, updateWrapper);
        if (updatedRows == 0) {
            return false;
        }
        PaymentOrder paymentOrder = findByCheckoutToken(token);
        if (paymentOrder == null) {
            throw new IllegalStateException("支付状态已更新，但查不到对应支付单");
        }
        PaymentCallbackTask task = new PaymentCallbackTask();
        task.setPlatformPaymentNo(paymentOrder.getPlatformPaymentNo());
        paymentCallbackTaskMapper.insert(task);
        return true;
    }

    @Transactional
    public boolean markFailed(String token) {
        LambdaUpdateWrapper<PaymentOrder> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(PaymentOrder::getCheckoutToken, token)
                .eq(PaymentOrder::getStatus, "PENDING")
                .set(PaymentOrder::getStatus, "FAILED");

        int updatedRows = paymentOrderMapper.update(null, updateWrapper);
        if (updatedRows == 0) {
            return false;
        }
        PaymentOrder paymentOrder = findByCheckoutToken(token);
        if (paymentOrder == null) {
            throw new IllegalStateException("支付状态已更新，但查不到对应支付单");
        }
        PaymentCallbackTask task = new PaymentCallbackTask();
        task.setPlatformPaymentNo(paymentOrder.getPlatformPaymentNo());
        paymentCallbackTaskMapper.insert(task);
        return true;
    }
}
