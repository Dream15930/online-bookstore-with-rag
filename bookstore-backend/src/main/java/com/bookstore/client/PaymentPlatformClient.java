package com.bookstore.client;

import lombok.Data;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class PaymentPlatformClient {

    private final RestClient restClient;

    public PaymentPlatformClient(
            RestClient.Builder builder,
            @Value("${payment.platform-base-url}") String platformBaseUrl) {
        this.restClient = builder.baseUrl(platformBaseUrl).build();
    }

    public CreatePaymentResponse createPayment(String merchantPaymentNo, Integer amountCents) {
        CreatePaymentRequest request = new CreatePaymentRequest(merchantPaymentNo, amountCents);

        return restClient.post()
                .uri("/api/payments")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(CreatePaymentResponse.class);
    }

    private record CreatePaymentRequest(String merchantPaymentNo, Integer amountCents) {
    }

    public record CreatePaymentResponse(
            String platformPaymentNo,
            String merchantPaymentNo,
            String status,
            String checkoutUrl) {
    }
}