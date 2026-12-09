package com.bookstore.payment;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class MockPaymentApplication {

    public static void main(String[] args) {
        SpringApplication.run(MockPaymentApplication.class, args);
    }
}
