package com.bookstore.kafka;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@Profile("kafka-demo")
public class KafkaDemoConsumer {

    @KafkaListener(
            topics = "bookstore-test",
            groupId = "bookstore-demo",
            properties = "auto.offset.reset=earliest"
    )
    public void onMessage(String message) {
        log.info("收到 Kafka 消息：{}", message);
    }
}