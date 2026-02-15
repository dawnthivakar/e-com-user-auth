package com.e_com.user.consumer;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class ReviewEventConsumer {

    private static final String TOPIC = "review-added-events";
    private static final String GROUP_ID = "user-service-group";

    @KafkaListener(topics = TOPIC, groupId = GROUP_ID, containerFactory = "kafkaListenerContainerFactory")
    public void consumeReviewAddedEvent(String reviewMessage) {
        System.out.println("Received Review Added Event: " + reviewMessage);

        // Here you can implement any additional processing if needed
    }
}
