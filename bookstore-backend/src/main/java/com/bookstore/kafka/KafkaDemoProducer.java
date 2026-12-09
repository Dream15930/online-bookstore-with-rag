package com.bookstore.kafka;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

@Component
@Profile("kafka-demo")
public class KafkaDemoProducer implements ApplicationRunner {

    private final KafkaTemplate<String, String> kafkaTemplate;

    public KafkaDemoProducer(KafkaTemplate<String, String> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        kafkaTemplate.send("bookstore-test", "hello from bookstore1")
                     .get(10, TimeUnit.SECONDS);
    }
}