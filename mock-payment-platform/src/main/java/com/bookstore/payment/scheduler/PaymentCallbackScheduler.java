package com.bookstore.payment.scheduler;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.bookstore.payment.client.PaymentCallbackClient;
import com.bookstore.payment.entity.PaymentCallbackTask;
import com.bookstore.payment.entity.PaymentOrder;
import com.bookstore.payment.mapper.PaymentCallbackTaskMapper;
import com.bookstore.payment.mapper.PaymentOrderMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

import java.time.LocalDateTime;
import java.util.List;

@Component
@Slf4j
public class PaymentCallbackScheduler {
    private final PaymentCallbackTaskMapper paymentCallbackTaskMapper;
    private final PaymentOrderMapper paymentOrderMapper;
    private final PaymentCallbackClient paymentCallbackClient;
    public PaymentCallbackScheduler(PaymentCallbackTaskMapper paymentCallbackTaskMapper, PaymentOrderMapper paymentOrderMapper, PaymentCallbackClient paymentCallbackClient) {
        this.paymentCallbackTaskMapper = paymentCallbackTaskMapper;
        this.paymentOrderMapper = paymentOrderMapper;
        this.paymentCallbackClient = paymentCallbackClient;
    }


    @Scheduled(fixedDelay = 5000)
    public void scanDueTasks() {
        LambdaQueryWrapper<PaymentCallbackTask> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(PaymentCallbackTask::getStatus, "PENDING")
                    .le(PaymentCallbackTask::getNextAttemptAt, LocalDateTime.now())
                    .orderByAsc(PaymentCallbackTask::getNextAttemptAt)
                    .last("limit 20");
        List<PaymentCallbackTask> tasks = paymentCallbackTaskMapper.selectList(queryWrapper);

        for (PaymentCallbackTask task : tasks) {
            LambdaUpdateWrapper<PaymentCallbackTask> update = new LambdaUpdateWrapper<>();
            update.eq(PaymentCallbackTask::getId, task.getId())
                    .eq(PaymentCallbackTask::getStatus, "PENDING")
                    .setSql("attempt_count = attempt_count + 1");

            try {
                PaymentOrder order = paymentOrderMapper.selectById(task.getPlatformPaymentNo());
                if (order == null) {
                    throw new IllegalStateException("找不到通知任务对应的支付单");
                }

                paymentCallbackClient.notifyResult(order);
                update.set(PaymentCallbackTask::getStatus, "SENT")
                        .set(PaymentCallbackTask::getLastError, null);
            } catch (RuntimeException e) {
                /*回调重试，30秒一次，重试5次后60秒一次，重试10次后180秒一次*/
                int attempts = task.getAttemptCount() + 1;

                long delaySeconds = 30;
                if (attempts >= 10) {
                    delaySeconds = 180;
                } else if (attempts >= 5) {
                    delaySeconds = 60;
                }

                update.set(PaymentCallbackTask::getNextAttemptAt,
                        LocalDateTime.now().plusSeconds(delaySeconds));

                String lastError;
                if (e instanceof RestClientResponseException responseException) {
                    lastError = "回调返回 HTTP " + responseException.getStatusCode().value();
                } else if (e instanceof ResourceAccessException) {
                    lastError = "回调请求发生 I/O 错误";
                } else if (e instanceof IllegalStateException && e.getMessage() != null) {
                    lastError = e.getMessage();
                } else {
                    lastError = "处理回调失败：" + e.getClass().getSimpleName();
                }

                update.set(PaymentCallbackTask::getLastError,
                        lastError.substring(0, Math.min(lastError.length(), 255)));
                log.warn("支付通知处理失败，任务 ID={}，尝试次数={}，{} 秒后重试",
                        task.getId(), attempts, delaySeconds, e);
            }

            paymentCallbackTaskMapper.update(null, update);
        }
    }
}
