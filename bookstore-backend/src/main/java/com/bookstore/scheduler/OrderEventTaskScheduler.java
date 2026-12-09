package com.bookstore.scheduler;

import lombok.extern.slf4j.Slf4j;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.bookstore.entity.OrderEventTask;
import com.bookstore.mapper.OrderEventTaskMapper;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Slf4j
@Component
public class OrderEventTaskScheduler {
    private final OrderEventTaskMapper orderEventTaskMapper;
    private final KafkaTemplate<String, String> kafkaTemplate;
    public OrderEventTaskScheduler(OrderEventTaskMapper orderEventTaskMapper, KafkaTemplate<String, String> kafkaTemplate) {
        this.orderEventTaskMapper = orderEventTaskMapper;
        this.kafkaTemplate = kafkaTemplate;
    }

    @Scheduled(fixedDelay = 5000)
    public void scanDueTasks() {
        LambdaQueryWrapper<OrderEventTask> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(OrderEventTask::getStatus, "PENDING")
                    .le(OrderEventTask::getNextAttemptAt, LocalDateTime.now())
                    .orderByAsc(OrderEventTask::getNextAttemptAt)
                    .last("limit 20");
        List<OrderEventTask> tasks = orderEventTaskMapper.selectList(queryWrapper);

        for (OrderEventTask task : tasks) {
            LambdaUpdateWrapper<OrderEventTask> update = new LambdaUpdateWrapper<>();
            update.eq(OrderEventTask::getId, task.getId())
                    .eq(OrderEventTask::getStatus, "PENDING")
                    .setSql("attempt_count = attempt_count + 1");

            try {
                kafkaTemplate.send("order-events", task.getOrderId().toString(), task.getPayload())
                             .get(10, TimeUnit.SECONDS);
                update.set(OrderEventTask::getStatus, "PUBLISHED");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (ExecutionException | TimeoutException | RuntimeException e) {
                update.set(OrderEventTask::getNextAttemptAt, LocalDateTime.now().plusSeconds(30));
                log.warn("订单事件发布失败，任务 ID={}", task.getId(), e);
            }

            orderEventTaskMapper.update(null, update);
        }
    }
}
