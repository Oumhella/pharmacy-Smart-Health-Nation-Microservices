package com.g4.msmdpclinique.integration.kafka;

import com.g4.msmdpclinique.service.TopicBIngestionService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Topic B, owned by G5 (DPI_Reference.md §4.5). The topic name is a setting; its default is
 * {@code g5.dossier.updated}. Failures are left to propagate: the error handler of {@code KafkaConfig} sends them
 * to the dead-letter topic.
 */
@Component
public class TopicBConsumer {

    private final TopicBIngestionService ingestion;

    public TopicBConsumer(TopicBIngestionService ingestion) {
        this.ingestion = ingestion;
    }

    @KafkaListener(topics = "${mdp.kafka.topics.inbound-b}")
    public void onDossierUpdated(String payload) {
        ingestion.ingest(payload);
    }
}
