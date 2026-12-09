package com.bookstore.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.bookstore.client.PaymentPlatformClient;
import com.bookstore.entity.Order;
import com.bookstore.entity.OrderEventTask;
import com.bookstore.entity.OrderPayment;
import com.bookstore.exception.ErrorCode;
import com.bookstore.kafka.OrderPaidEvent;
import com.bookstore.mapper.OrderEventTaskMapper;
import com.bookstore.mapper.OrderMapper;
import com.bookstore.mapper.OrderPaymentMapper;
import com.bookstore.service.OrderPaymentService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.util.UUID;

@Service
public class OrderPaymentServiceImpl implements OrderPaymentService {
    private final OrderPaymentMapper orderPaymentMapper;
    private final OrderMapper orderMapper;
    private final PaymentPlatformClient paymentPlatformClient;
    private final TransactionTemplate transactionTemplate;
    private final OrderEventTaskMapper orderEventTaskMapper;
    private final ObjectMapper objectMapper;

    public OrderPaymentServiceImpl(OrderPaymentMapper orderPaymentMapper, OrderMapper orderMapper, PaymentPlatformClient paymentPlatformClient, TransactionTemplate transactionTemplate, OrderEventTaskMapper orderEventTaskMapper, ObjectMapper objectMapper) {
        this.orderPaymentMapper = orderPaymentMapper;
        this.orderMapper = orderMapper;
        this.paymentPlatformClient = paymentPlatformClient;
        this.transactionTemplate=transactionTemplate;
        this.orderEventTaskMapper = orderEventTaskMapper;
        this.objectMapper = objectMapper;

    }

    @Override
    public OrderPayment createAttempt(Long orderId, Long userId) {
        return transactionTemplate.execute(transaction -> {
            Order order = orderMapper.selectOwnedOrderForUpdate(orderId, userId);
            if (order == null) {
                throw ErrorCode.ORDER_NOT_FOUND.ex();
            }
            if (!"pending".equals(order.getStatus())) {
                throw ErrorCode.ORDER_STATUS_ERROR.ex();
            }

            LambdaQueryWrapper<OrderPayment> query = new LambdaQueryWrapper<>();
            query.eq(OrderPayment::getOrderId, orderId)
                    .in(OrderPayment::getStatus, "CREATING", "PENDING")
                    .orderByDesc(OrderPayment::getId)
                    .last("LIMIT 1");

            OrderPayment existing = orderPaymentMapper.selectOne(query);
            if (existing != null) {
                return existing;
            }

            OrderPayment orderPayment = new OrderPayment();
            orderPayment.setOrderId(orderId);
            orderPayment.setAmountCents(order.getTotalAmount().movePointRight(2).intValueExact());
            orderPayment.setStatus("CREATING");
            orderPayment.setMerchantPaymentNo(UUID.randomUUID().toString());
            orderPaymentMapper.insert(orderPayment);
            return orderPayment;
        });
    }

    @Override
    public String startPayment(Long orderId, Long userId) {
        OrderPayment orderPayment = createAttempt(orderId, userId);
        if ("PENDING".equals(orderPayment.getStatus())
                && StringUtils.hasText(orderPayment.getCheckoutUrl())) {
            return orderPayment.getCheckoutUrl();
        }

        PaymentPlatformClient.CreatePaymentResponse response = paymentPlatformClient.createPayment(orderPayment.getMerchantPaymentNo(), orderPayment.getAmountCents());

        if (response == null
                || !orderPayment.getMerchantPaymentNo().equals(response.merchantPaymentNo())
                || !"PENDING".equals(response.status())
                || !StringUtils.hasText(response.platformPaymentNo())
                || !StringUtils.hasText(response.checkoutUrl())) {
            throw new IllegalStateException("支付平台返回的支付单信息无效");
        }

        LambdaUpdateWrapper<OrderPayment> update = new LambdaUpdateWrapper<>();
        update.eq(OrderPayment::getId, orderPayment.getId())
                .eq(OrderPayment::getStatus, "CREATING")
                .set(OrderPayment::getPlatformPaymentNo, response.platformPaymentNo())
                .set(OrderPayment::getCheckoutUrl, response.checkoutUrl())
                .set(OrderPayment::getStatus, "PENDING");

        int affectedRows = orderPaymentMapper.update(null, update);
        if (affectedRows == 1) {
            return response.checkoutUrl();
        }

        OrderPayment saved = orderPaymentMapper.selectById(orderPayment.getId());
        if (saved != null
                && "PENDING".equals(saved.getStatus())
                && response.platformPaymentNo().equals(saved.getPlatformPaymentNo())
                && StringUtils.hasText(saved.getCheckoutUrl())) {
            return saved.getCheckoutUrl();
        }

        throw new IllegalStateException("本地支付记录未能更新为待支付");
    }

    @Transactional
    @Override
    public void confirmPayment(String merchantPaymentNo, String platformPaymentNo, int amountCents) {
        OrderPayment orderPayment = orderPaymentMapper.selectByMerchantPaymentNoForUpdate(merchantPaymentNo);
        if (orderPayment == null) {
            throw new IllegalStateException("支付记录不存在");
        }
        if (!orderPayment.getAmountCents().equals(amountCents)) {
            throw new IllegalStateException("支付记录金额异常");
        }
        if (!StringUtils.hasText(platformPaymentNo)
                || !platformPaymentNo.equals(orderPayment.getPlatformPaymentNo())) {
            throw new IllegalStateException("支付记录平台支付单号异常");
        }

        if("SUCCEEDED".equals(orderPayment.getStatus())) {
            return;
        }
        // 更新订单状态为已支付
        LambdaUpdateWrapper<Order> updateOrder = new LambdaUpdateWrapper<>();
        updateOrder.eq(Order::getId, orderPayment.getOrderId())
                .eq(Order::getStatus, "pending")
                .set(Order::getStatus, "paid");
        int orderAffectedRows = orderMapper.update(null, updateOrder);
        if (orderAffectedRows != 1) {
            throw new IllegalStateException("订单未能更新为已支付");
        }

        // 更新支付记录为已完成
        LambdaUpdateWrapper<OrderPayment> updatePayment = new LambdaUpdateWrapper<>();
        updatePayment.eq(OrderPayment::getId, orderPayment.getId())
                .eq(OrderPayment::getStatus, "PENDING")
                .set(OrderPayment::getStatus, "SUCCEEDED");
        int orderPaymentAffectedRows = orderPaymentMapper.update(null, updatePayment);
        if (orderPaymentAffectedRows != 1) {
            throw new IllegalStateException("支付记录未能更新为已完成");
        }

        // 创建订单已支付事件
        OrderPaidEvent event = new OrderPaidEvent(
                orderPayment.getOrderId(), platformPaymentNo, amountCents);

        OrderEventTask task = new OrderEventTask();
        task.setOrderId(orderPayment.getOrderId());
        task.setEventType("ORDER_PAID");

        try {
            task.setPayload(objectMapper.writeValueAsString(event));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("订单已支付事件序列化失败", e);
        }
        orderEventTaskMapper.insert(task);
    }

    @Transactional
    @Override
    public void confirmFailure(String merchantPaymentNo, String platformPaymentNo, int amountCents) {
        OrderPayment orderPayment = orderPaymentMapper.selectByMerchantPaymentNoForUpdate(merchantPaymentNo);
        if (orderPayment == null) {
            throw new IllegalStateException("支付记录不存在");
        }
        if (!orderPayment.getAmountCents().equals(amountCents)) {
            throw new IllegalStateException("支付记录金额异常");
        }
        if (!StringUtils.hasText(platformPaymentNo)
                || !platformPaymentNo.equals(orderPayment.getPlatformPaymentNo())) {
            throw new IllegalStateException("支付记录平台支付单号异常");
        }

        if("FAILED".equals(orderPayment.getStatus())) {
            return;
        }
        // 更新支付记录为失败
        LambdaUpdateWrapper<OrderPayment> updatePayment = new LambdaUpdateWrapper<>();
        updatePayment.eq(OrderPayment::getId, orderPayment.getId())
                .eq(OrderPayment::getStatus, "PENDING")
                .set(OrderPayment::getStatus, "FAILED");
        int orderPaymentAffectedRows = orderPaymentMapper.update(null, updatePayment);
        if (orderPaymentAffectedRows != 1) {
            throw new IllegalStateException("支付记录未能更新为失败");
        }
    }
}
