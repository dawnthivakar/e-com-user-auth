package com.e_com.user.consumer;

import com.e_com.user.event.ReviewAddedEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class ReviewEventConsumer {

    private static final String TOPIC = "review-added-events";
    private static final String GROUP_ID = "user-service-group";

    @KafkaListener(topics = TOPIC, groupId = GROUP_ID)
    public void consumeReviewAddedEvent(ReviewAddedEvent event) {
        log.info("Review ID: {}, Product ID: {}, User ID: {}, Rating: {}, Comment: {}",
                event.getReviewId(), event.getProductId(), event.getUserId(), event.getRating(), event.getComment());

        // TODO: Try sending the payload data to email/message to the mobile number
    }
}
