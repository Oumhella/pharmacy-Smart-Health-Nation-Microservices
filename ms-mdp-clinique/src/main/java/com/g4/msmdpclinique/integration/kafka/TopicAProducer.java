package com.g4.msmdpclinique.integration.kafka;

import com.g4.msmdpclinique.config.MdpProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * Topic A (DPI_Reference.md §4.4): the up-to-date dossier of a patient who granted {@code research_consent},
 * for G3. We are its only producer. The message is the whole dossier as a FHIR Bundle (the payload of
 * {@code $everything}, but with the minimal Patient: no CIN, contact or address), keyed by the patient's INS. Deciding what to send, and to whom, is
 * {@code DossierPublicationService}; this class only puts it on the topic.
 */
@Component
public class TopicAProducer {

    private static final Logger log = LoggerFactory.getLogger(TopicAProducer.class);

    private final KafkaTemplate<String, String> template;
    private final String topic;

    public TopicAProducer(KafkaTemplate<String, String> template, MdpProperties properties) {
        this.template = template;
        this.topic = properties.kafka().topics().outboundA();
    }

    /** Asynchronous: returns once the message is handed to the producer; a failure to deliver is only logged. */
    public void send(String key, String dossier) {
        template.send(topic, key, dossier).whenComplete((result, failure) -> {
            if (failure != null) {
                log.warn("Dossier {} not published on {}: {}", key, topic, failure.toString());
            } else {
                log.debug("Dossier {} published on {} (partition {}, offset {})", key, topic,
                        result.getRecordMetadata().partition(), result.getRecordMetadata().offset());
            }
        });
    }
}
