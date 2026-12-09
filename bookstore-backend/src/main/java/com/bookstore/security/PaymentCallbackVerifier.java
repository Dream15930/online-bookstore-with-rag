package com.bookstore.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;

@Component
public class PaymentCallbackVerifier {

    private static final String ALGORITHM = "HmacSHA256";
    private static final long MAX_CLOCK_SKEW_SECONDS = 300;

    private final SecretKeySpec key;

    public PaymentCallbackVerifier(@Value("${PAYMENT_CALLBACK_SECRET}") String secret) {
        if (secret.isBlank()) {
            throw new IllegalArgumentException("支付回调密钥不能为空");
        }
        this.key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM);
    }

    public boolean verify(String timestamp, String signature, byte[] rawBody) {
        if (timestamp == null || signature == null || signature.length() != 64 || rawBody == null) {
            return false;
        }

        long sentAt;
        byte[] receivedSignature;
        try {
            sentAt = Long.parseLong(timestamp);
            receivedSignature = HexFormat.of().parseHex(signature);
        } catch (IllegalArgumentException e) {
            return false;
        }

        long now = Instant.now().getEpochSecond();
        if (sentAt < now - MAX_CLOCK_SKEW_SECONDS || sentAt > now + MAX_CLOCK_SKEW_SECONDS) {
            return false;
        }

        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(key);
            mac.update((timestamp + ".").getBytes(StandardCharsets.UTF_8));
            byte[] expectedSignature = mac.doFinal(rawBody);
            return MessageDigest.isEqual(expectedSignature, receivedSignature);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("无法计算支付回调签名", e);
        }
    }
}
