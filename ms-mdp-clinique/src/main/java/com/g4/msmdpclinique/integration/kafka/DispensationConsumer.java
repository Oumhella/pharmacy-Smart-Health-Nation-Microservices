package com.g4.msmdpclinique.integration.kafka;

import com.g4.msmdpclinique.service.DispensationService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Topic C, owned by G2 (DPI_Reference.md §4.6). The topic name is a setting; its default is
 * {@code g2.dispensation.completed}. Failures are left to propagate: the error handler of
 * {@code KafkaConfig} sends them to the dead-letter topic.
 */
@Component
public class DispensationConsumer {

    private final DispensationService dispensations;

    public DispensationConsumer(DispensationService dispensations) {
        this.dispensations = dispensations;
    }

    @KafkaListener(topics = "${mdp.kafka.topics.inbound-c}")
    public void onDispensation(String payload) {
        dispensations.record(payload);
    }
}
