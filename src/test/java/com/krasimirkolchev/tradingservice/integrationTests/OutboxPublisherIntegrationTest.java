package com.krasimirkolchev.tradingservice.integrationTests;

import com.krasimirkolchev.apicommon.enums.TradeEventType;
import com.krasimirkolchev.apicommon.event.TradeEvent;
import com.krasimirkolchev.tradingservice.messaging.OutboxPublisher;
import com.krasimirkolchev.tradingservice.persistence.OutboxEvent;
import eu.rekawek.toxiproxy.model.ToxicDirection;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

import static com.krasimirkolchev.tradingservice.common.TradeTestsCommon.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

class OutboxPublisherIntegrationTest extends BaseIntegrationTest {
    @Autowired
    private OutboxPublisher outboxPublisher;
    @Value("${spring.kafka.topics.trade-events}")
    private String tradeEventsTopic;
    private KafkaConsumer<String, String> consumer;

    @BeforeEach
    void setUp() {
        Map<String, Object> consumerProps = new HashMap<>();
        consumerProps.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafkaBootstrapServers());
        consumerProps.put(ConsumerConfig.GROUP_ID_CONFIG, "outbox-publisher-it-" + UUID.randomUUID());
        consumerProps.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        consumerProps.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        consumerProps.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");

        consumer = new KafkaConsumer<>(consumerProps);
        consumer.subscribe(List.of(tradeEventsTopic));
    }

    @AfterEach
    void tearDown() throws IOException {
        if (consumer != null) {
            consumer.close();
        }
    }

    @Test
    void publish_claimedEvent_sendsToKafkaAndMarksPublished() throws Exception {
        String sagaId = UUID.randomUUID().toString();
        OutboxEvent saved = persistOutboxEvent(sagaId, TradeEventType.TRADE_REQUESTED);

        outboxPublisher.publish();

        Map<String, ConsumerRecord<String, String>> records = awaitRecords(Duration.ofSeconds(10), sagaId);
        assertThat(records).containsKey(sagaId);


        TradeEvent published = objectMapper.readValue(records.get(sagaId).value(), TradeEvent.class);
        assertThat(published.getSagaId()).isEqualTo(sagaId);
        assertThat(published.getTradeEventType()).isEqualTo(TradeEventType.TRADE_REQUESTED);

        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> {
                    OutboxEvent current = outboxEventRepository.findById(saved.getId()).orElseThrow();
                    assertThat(current.isPublished()).isTrue();
                    assertThat(current.isProcessing()).isFalse();
                    assertThat(current.isFailed()).isFalse();
                    assertThat(current.getPublishedAt()).isNotNull();
                });
    }

    @Test
    void publish_multipleClaimedEvents_publishesAndMarksEachIndependently() throws Exception {
        String sagaId1 = UUID.randomUUID().toString();
        String sagaId2 = UUID.randomUUID().toString();
        OutboxEvent first = persistOutboxEvent(sagaId1, TradeEventType.TRADE_REQUESTED);
        OutboxEvent second = persistOutboxEvent(sagaId2, TradeEventType.TRADE_EXECUTED);

        outboxPublisher.publish();

        assertThat(awaitRecords(Duration.ofSeconds(10), sagaId1, sagaId2)).containsKeys(sagaId1, sagaId2);

        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> {
                    assertThat(outboxEventRepository.findById(first.getId()).orElseThrow().isPublished()).isTrue();
                    assertThat(outboxEventRepository.findById(second.getId()).orElseThrow().isPublished()).isTrue();
                });

    }

    @Test
    void publish_invalidJsonPayload_marksEventFailedAndDoesNotPublish() {
        String sagaId = UUID.randomUUID().toString();
        String payload = """
                {"eventId":"evt-1","sagaId":"%s","tradeEventType":"INVALID_TYPE"}
                """.formatted(sagaId);
        OutboxEvent invalid = new OutboxEvent(sagaId, TradeEventType.TRADE_REQUESTED.name(), payload);
        OutboxEvent saved = outboxEventRepository.saveAndFlush(invalid);

        outboxPublisher.publish();

        OutboxEvent current = outboxEventRepository.findById(saved.getId()).orElseThrow();
        assertThat(current.isFailed()).isTrue();
        assertThat(current.isProcessing()).isFalse();
        assertThat(current.isPublished()).isFalse();
        assertThat(current.getFailureReason()).contains("Invalid TradeEvent payload");

        assertThat(awaitRecords(Duration.ofSeconds(3), sagaId)).isEmpty();
    }

    @Test
    void publish_whenKafkaIsUnavailable_releasesTheEventForRetryAndPublishesOnceKafkaIsBack() throws Exception {
        String sagaId = UUID.randomUUID().toString();
        OutboxEvent saved = persistOutboxEvent(sagaId, TradeEventType.TRADE_REQUESTED);

        disableKafka();
        outboxPublisher.publish();

        await().atMost(Duration.ofSeconds(20))
                .pollInterval(Duration.ofSeconds(1))
                .untilAsserted(() -> {
                    OutboxEvent current = outboxEventRepository.findById(saved.getId()).orElseThrow();
                    assertThat(current.isPublished()).isFalse();
                    assertThat(current.isProcessing()).isFalse();
                    assertThat(current.isFailed()).isFalse();
                    assertThat(current.getRetryCount()).isGreaterThanOrEqualTo(1);
                });

        enableKafka();
        outboxPublisher.publish();

        await().atMost(Duration.ofSeconds(10))
                .pollInterval(Duration.ofSeconds(1))
                .untilAsserted(() -> {
                    OutboxEvent current = outboxEventRepository.findById(saved.getId()).orElseThrow();
                    assertThat(current.isPublished()).isTrue();
                    assertThat(current.isProcessing()).isFalse();
                    assertThat(current.isFailed()).isFalse();
                });
        assertThat(awaitRecords(Duration.ofSeconds(10), sagaId)).containsKey(sagaId);
    }

    private static void disableKafka() throws IOException {
        kafkaProxy.toxics().bandwidth("kafka-downstream", ToxicDirection.DOWNSTREAM, 0);
        kafkaProxy.toxics().bandwidth("kafka-upstream", ToxicDirection.UPSTREAM, 0);
    }

    private static void enableKafka() throws IOException {
        kafkaProxy.toxics().get("kafka-downstream").remove();
        kafkaProxy.toxics().get("kafka-upstream").remove();
    }

    private OutboxEvent persistOutboxEvent(String sagaId, TradeEventType type) throws Exception {
        TradeEvent event = new TradeEvent();
        event.setEventId(UUID.randomUUID().toString());
        event.setSagaId(sagaId);
        event.setTradeEventType(type);
        event.setKeycloakId(KEYCLOAK_ID);
        event.setFromCurrency(BASE_CURRENCY);
        event.setToCurrency(QUOTE_CURRENCY);
        event.setCreatedAt(Instant.now());

        String payload = objectMapper.writeValueAsString(event);
        OutboxEvent outboxEvent = new OutboxEvent(sagaId, type.name(), payload);
        return outboxEventRepository.saveAndFlush(outboxEvent);
    }

    private Map<String, ConsumerRecord<String, String>> awaitRecords(Duration timeout, String... keys) {
        Set<String> wanted = Set.of(keys);
        Map<String, ConsumerRecord<String, String>> found = new HashMap<>();
        long deadline = System.nanoTime() + timeout.toNanos();

        while (found.size() < wanted.size() && System.nanoTime() < deadline) {
            for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(500))) {
                if (wanted.contains(record.key())) {
                    found.put(record.key(), record);
                }
            }
        }
        return found;
    }

}