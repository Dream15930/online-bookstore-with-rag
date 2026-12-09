package com.bookstore.payment.client;

import com.bookstore.payment.entity.PaymentOrder;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.util.HexFormat;

@Component
public class PaymentCallbackClient {

    private static final String ALGORITHM = "HmacSHA256";

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String callbackUrl;
    private final SecretKeySpec key;

    public PaymentCallbackClient(
            RestClient.Builder builder,
            ObjectMapper objectMapper,
            @Value("${payment.callback-url}") String callbackUrl,
            @Value("${PAYMENT_CALLBACK_SECRET}") String secret) {
        this.restClient = builder.build();
        this.objectMapper = objectMapper;
        this.callbackUrl = callbackUrl;
        this.key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM);
    }

    public void notifyResult(PaymentOrder paymentOrder) {
        var notification = new PaymentNotification(
                paymentOrder.getMerchantPaymentNo(),
                paymentOrder.getPlatformPaymentNo(),
                paymentOrder.getAmountCents(),
                paymentOrder.getStatus()
        );

        String timestamp = Long.toString(Instant.now().getEpochSecond());
        byte[] rawBody;
        try {
            rawBody = objectMapper.writeValueAsBytes(notification);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("无法序列化支付通知", e);
        }

        String signature = sign(timestamp, rawBody);
        var response = restClient.post()
                .uri(callbackUrl)
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Payment-Timestamp", timestamp)
                .header("X-Payment-Signature", signature)
                .body(rawBody)
                .retrieve()
                .toBodilessEntity();

        if (!HttpStatus.NO_CONTENT.equals(response.getStatusCode())) {
            throw new IllegalStateException("书店未确认支付通知，HTTP " + response.getStatusCode().value());
        }
    }


    private String sign(String timestamp, byte[] rawBody) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(key);
            mac.update((timestamp + ".").getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(mac.doFinal(rawBody));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("无法生成支付回调签名", e);
        }
    }

    private record PaymentNotification(
            String merchantPaymentNo,
            String platformPaymentNo,
            Integer amountCents,
            String status) {
    }
}