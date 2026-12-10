package com.krasimirkolchev.tradingservice.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krasimirkolchev.apicommon.event.TradeEvent;
import com.krasimirkolchev.tradingservice.persistence.OutboxEvent;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.CompletableFuture;

@Slf4j
@Service
public class OutboxPublisher {
    @Value("${spring.kafka.topics.trade-events}")
    private String topic;
    private final OutboxEventsClaimer outboxEventsClaimer;
    private final OutboxEventStatusService outboxEventStatusService;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final ObjectMapper objectMapper;

    @Autowired
    public OutboxPublisher(
            OutboxEventsClaimer outboxEventsClaimer,
            OutboxEventStatusService outboxEventStatusService,
            KafkaTemplate<String, Object> kafkaTemplate,
            ObjectMapper objectMapper) {
        this.outboxEventsClaimer = outboxEventsClaimer;
        this.outboxEventStatusService = outboxEventStatusService;
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
    }

    @Scheduled(fixedDelayString = "${outbox.publisher.fixed-delay}")
    public void publish() {
        List<OutboxEvent> events = outboxEventsClaimer.claimEvents();

        for (OutboxEvent event : events) {
            publishEvent(event);
        }
    }

    private void publishEvent(OutboxEvent event) {
        TradeEvent payload;
        try {
            payload = objectMapper.readValue(event.getPayload(), TradeEvent.class);
        } catch (JsonProcessingException ex) {
            log.error("Invalid wallet trade event: id:{}, type:{}",
                    event.getId(), event.getEventType(), ex);
            outboxEventStatusService.markAsFailed(event, "Invalid TradeEvent payload: " + ex.getMessage());
            return;
        }

        try {
            CompletableFuture<SendResult<String, Object>> send = kafkaTemplate
                    .send(topic, event.getAggregateId(), payload);

            send.whenComplete((result, ex) -> {
                if (ex == null) {
                    outboxEventStatusService.markPublished(event);
                    log.info("Kafka send succeeded: eventId:{}, topic:{}, partition:{}, offset:{}",
                            event.getId(),
                            result.getRecordMetadata().topic(),
                            result.getRecordMetadata().partition(),
                            result.getRecordMetadata().offset()
                    );
                } else {
                    log.error("Kafka send failed event:{}", event.getId(), ex);
                    outboxEventStatusService.resetProcessing(event);
                }
            });
        } catch (RuntimeException ex) {
            log.error("Kafka unavailable. Unable to publish outbox event:{}", event.getId(), ex);
            outboxEventStatusService.resetProcessing(event);
        }
    }
}
