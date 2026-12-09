package com.bookstore.payment.controller;

import com.bookstore.payment.client.PaymentCallbackClient;
import com.bookstore.payment.entity.PaymentOrder;
import com.bookstore.payment.service.PaymentOrderService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.util.UriUtils;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;

@Slf4j
@RestController
@RequestMapping("/checkout")
public class CheckoutController {
    private final PaymentOrderService paymentOrderService;
    private final PaymentCallbackClient paymentCallbackClient;

    public CheckoutController(PaymentOrderService paymentOrderService,
                              PaymentCallbackClient paymentCallbackClient) {
        this.paymentOrderService = paymentOrderService;
        this.paymentCallbackClient = paymentCallbackClient;

    }

    @GetMapping(value = "/{token}", produces = "text/html;charset=UTF-8")
    public ResponseEntity<String> getCheckoutPage(@PathVariable String token) {
        PaymentOrder paymentOrder = paymentOrderService.findByCheckoutToken(token);
        if (paymentOrder == null) {
            return ResponseEntity.notFound().build();
        }
        String status = paymentOrder.getStatus();
        String statusLabel = switch (status) {
            case "PENDING" -> "待支付";
            case "SUCCEEDED" -> "支付成功";
            case "FAILED" -> "支付失败";
            default -> status;
        };
        String paymentForm = "";
        if ("PENDING".equals(status)) {
            String checkoutPath = HtmlUtils.htmlEscape(UriUtils.encodePathSegment(token, StandardCharsets.UTF_8));
            paymentForm = """
                    <form class="payment-form" method="post" action="./%s/pay">
                        <div class="payment-actions">
                            <button type="submit">模拟支付成功</button>
                            <button type="submit" class="payment-failure" formaction="./%s/fail">模拟支付失败</button>
                        </div>
                        <p class="payment-error" role="alert" hidden></p>
                    </form>
                    """.formatted(checkoutPath, checkoutPath);
        }
        String page = """
                <!doctype html>
                <html lang="zh-CN">
                <head>
                    <meta charset="utf-8">
                    <meta name="viewport" content="width=device-width, initial-scale=1">
                    <meta name="referrer" content="no-referrer">
                    <title>模拟收银台</title>
                    <link rel="stylesheet" href="../checkout.css">
                    <script src="../checkout.js" defer></script>
                </head>
                <body>
                    <main class="checkout">
                        <h1>模拟收银台</h1>
                        <dl>
                            <div class="amount"><dt>应付金额</dt><dd>¥%s</dd></div>
                            <div class="status"><dt>支付状态</dt><dd>%s</dd></div>
                        </dl>
                        %s
                    </main>
                </body>
                </html>
                """.formatted(BigDecimal.valueOf(paymentOrder.getAmountCents(), 2).toPlainString(),
                HtmlUtils.htmlEscape(statusLabel), paymentForm);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(page);
    }

    @PostMapping("/{token}/pay")
    public ResponseEntity<String> pay(@PathVariable String token) {
        boolean isSucceeded = paymentOrderService.markSucceeded(token);
        PaymentOrder paymentOrder = paymentOrderService.findByCheckoutToken(token);
        if (isSucceeded) {
            return ResponseEntity.ok("Payment succeeded!");
        } else {
            if (paymentOrder == null) {
                return ResponseEntity.notFound().build();
            }
            return ResponseEntity.status(409).body("Payment already processed!");
        }
    }

    @PostMapping("/{token}/fail")
    public ResponseEntity<String> fail(@PathVariable String token) {
        boolean isFailed = paymentOrderService.markFailed(token);
        PaymentOrder paymentOrder = paymentOrderService.findByCheckoutToken(token);
        if (isFailed) {
            return ResponseEntity.ok("Payment failed!");
        } else {
            if (paymentOrder == null) {
                return ResponseEntity.notFound().build();
            }
            return ResponseEntity.status(409).body("Payment already processed!");
        }
    }
}
