package com.bookstore.kafka;

import com.bookstore.entity.OrderShippingReminder;
import com.bookstore.mapper.OrderShippingReminderMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.kafka.annotation.KafkaListener;

import org.springframework.stereotype.Component;

@Slf4j
@Component
public class OrderPaidConsumer {
    private final ObjectMapper objectMapper;
    private final OrderShippingReminderMapper orderShippingReminderMapper;

    public OrderPaidConsumer(ObjectMapper objectMapper, OrderShippingReminderMapper orderShippingReminderMapper) {
        this.objectMapper = objectMapper;
        this.orderShippingReminderMapper = orderShippingReminderMapper;
    }

    @KafkaListener(
            topics = "order-events",
            groupId = "bookstore-fulfillment",
            properties = "auto.offset.reset=earliest"
    )
    public void onMessage(String payload) throws JsonProcessingException {
        OrderPaidEvent event = objectMapper.readValue(payload, OrderPaidEvent.class);
        log.info("收到订单已支付事件，订单 ID={}，实付金额={} 分",
                event.getOrderId(), event.getAmountCents());

        OrderShippingReminder reminder = new OrderShippingReminder();
        reminder.setOrderId(event.getOrderId());
        try {
            orderShippingReminderMapper.insert(reminder);
        } catch (DuplicateKeyException e) {
            log.debug("待发货提醒已存在，订单 ID={}", event.getOrderId());
        }
    }
}
