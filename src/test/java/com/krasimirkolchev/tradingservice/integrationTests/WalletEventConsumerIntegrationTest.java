package com.krasimirkolchev.tradingservice.integrationTests;

import com.krasimirkolchev.apicommon.enums.TradeEventType;
import com.krasimirkolchev.apicommon.event.TradeEvent;
import com.krasimirkolchev.tradingservice.enums.SagaStatus;
import com.krasimirkolchev.tradingservice.enums.TradeSide;
import com.krasimirkolchev.tradingservice.messaging.OutboxPublisher;
import com.krasimirkolchev.tradingservice.persistence.TradeSaga;
import com.krasimirkolchev.tradingservice.saga.TradeExecutionServiceImpl;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.TimeUnit;

import static com.krasimirkolchev.tradingservice.common.TradeTestsCommon.buildSaga;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

class WalletEventConsumerIntegrationTest extends BaseIntegrationTest {
    @Autowired
    private TradeExecutionServiceImpl tradeExecutionService;
    @Autowired
    private OutboxPublisher outboxPublisher;
    @Autowired
    private KafkaTemplate<String, Object> kafkaTemplate;
    @Value("${spring.kafka.topics.wallet-events}")
    private String walletEventsTopic;
    @Value("${spring.kafka.bootstrap-servers}")
    private String bootstrapServers;
    private KafkaConsumer<String, String> dlqConsumer;

    @AfterEach
    void tearDown() {
        if (dlqConsumer != null) {
            dlqConsumer.close();
        }
    }

    @Test
    void consume_fundsReserved_transitionsSagaFromCreatedToFundsReserved() {
        TradeSaga saga = sagaRepository.saveAndFlush(buildSaga(SagaStatus.CREATED, TradeSide.BUY, "okx"));
        TradeEvent event = buildEvent(TradeEventType.FUNDS_RESERVED, saga);

        kafkaTemplate.send(walletEventsTopic, saga.getSagaId(), event);

        await().atMost(Duration.ofSeconds(10))
                .pollInterval(2000, TimeUnit.MILLISECONDS)
                 .untilAsserted(() -> {
            TradeSaga updated = sagaRepository.findById(saga.getSagaId()).orElseThrow();
            assertThat(updated.getSagaStatus()).isEqualTo(SagaStatus.FUNDS_RESERVED);
        });
    }

    @Test
    void consume_fundsReservationFailed_setsReasonAndTransitionsToReservationFailed() {
        TradeSaga saga = sagaRepository.saveAndFlush(buildSaga(SagaStatus.CREATED, TradeSide.BUY, "okx"));
        TradeEvent event = buildEvent(TradeEventType.FUNDS_RESERVATION_FAILED, saga);
        event.setReason("Insufficient funds");

        kafkaTemplate.send(walletEventsTopic, saga.getSagaId(), event);

        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> {
            TradeSaga updated = sagaRepository.findById(saga.getSagaId()).orElseThrow();
            assertThat(updated.getSagaStatus()).isEqualTo(SagaStatus.RESERVATION_FAILED);
            assertThat(updated.getFailureReason()).isEqualTo("Insufficient funds");
        });
    }

    @Test
    void consume_fundsConfirmed_transitionsAwaitingSettlementToCompleted() {
        TradeSaga saga = sagaRepository.saveAndFlush(buildSaga(SagaStatus.AWAITING_SETTLEMENT, TradeSide.BUY, "okx"));
        TradeEvent event = buildEvent(TradeEventType.FUNDS_CONFIRMED, saga);

        kafkaTemplate.send(walletEventsTopic, saga.getSagaId(), event);

        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> {
            TradeSaga updated = sagaRepository.findById(saga.getSagaId()).orElseThrow();
            assertThat(updated.getSagaStatus()).isEqualTo(SagaStatus.COMPLETED);
        });
    }

    @Test
    void consume_fundsReleased_transitionsWaitingCompensationConfirmationToCompensated() {
        TradeSaga saga = sagaRepository.saveAndFlush(
                buildSaga(SagaStatus.WAITING_COMPENSATION_CONFIRMATION, TradeSide.BUY, "okx"));
        TradeEvent event = buildEvent(TradeEventType.FUNDS_RELEASED, saga);

        kafkaTemplate.send(walletEventsTopic, saga.getSagaId(), event);

        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> {
            TradeSaga updated = sagaRepository.findById(saga.getSagaId()).orElseThrow();
            assertThat(updated.getSagaStatus()).isEqualTo(SagaStatus.COMPENSATED);
        });
    }

    @Test
    void consume_duplicateEvent_isIdempotentAndDoesNotErrorOrRouteToDeadLetter() {
        dlqConsumer = subscribeToDlt();
        TradeSaga saga = sagaRepository.saveAndFlush(buildSaga(SagaStatus.CREATED, TradeSide.BUY, "okx"));
        TradeEvent event = buildEvent(TradeEventType.FUNDS_RESERVED, saga);

        // Send the SAME event (same eventId) twice. If inbox dedup works, the second
        // delivery never reaches handleWalletEvent - if it did, it would attempt an
        // invalid FUNDS_RESERVED -> FUNDS_RESERVED "transition" (not a valid state
        // machine move) and throw, which would eventually route to the DLT since
        // InvalidSagaTransitionException isn't in the non-retryable exception list.
        kafkaTemplate.send(walletEventsTopic, saga.getSagaId(), event);
        kafkaTemplate.send(walletEventsTopic, saga.getSagaId(), event);

        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> {
            TradeSaga updated = sagaRepository.findById(saga.getSagaId()).orElseThrow();
            assertThat(updated.getSagaStatus()).isEqualTo(SagaStatus.FUNDS_RESERVED);
        });

        // Give any errant retry/DLT routing from the duplicate a bounded window to
        // show up; absence here is the actual assertion.
        Map<String, ConsumerRecord<String, String>> dltRecords = awaitRecords(Duration.ofSeconds(10), saga.getSagaId());
        dltRecords.forEach((k,v) -> System.out.println("=======" + k + "===" + v));
        assertThat(dltRecords).isEmpty();
    }

    @Test
    void consume_sagaNotFound_routesToDeadLetterTopicWithoutRetrying() {
        dlqConsumer = subscribeToDlt();
        String fakeSagaId = UUID.randomUUID().toString(); // intentionally never persisted
        TradeSaga saga = new TradeSaga();
        saga.setSagaId(UUID.randomUUID().toString());
        TradeEvent event = buildEvent(TradeEventType.FUNDS_RESERVED, saga);

        kafkaTemplate.send(walletEventsTopic, fakeSagaId, event);

        // TradeSagaNotFoundException is in KafkaConsumerConfig's non-retryable list,
        // so DefaultErrorHandler should skip the FixedBackOff retries entirely and
        // route straight to the DLT after the first failed attempt.
        Map<String, ConsumerRecord<String, String>> records = awaitRecords(Duration.ofSeconds(20), fakeSagaId);
        assertThat(records).containsKey(fakeSagaId);

    }

    private TradeEvent buildEvent(TradeEventType type, TradeSaga saga) {
        TradeEvent event = new TradeEvent();
        event.setEventId(UUID.randomUUID().toString());
        event.setSagaId(saga.getSagaId());
        event.setTradeEventType(type);
        event.setKeycloakId(saga.getKeycloakId());

        if (saga.getTradeSide() == TradeSide.BUY) {
            // BUY: spend quote currency, receive base currency
            event.setFromCurrency(saga.getQuoteCurrency());
            event.setToCurrency(saga.getBaseCurrency());
        } else {
            // SELL: spend base currency, receive quote currency
            event.setFromCurrency(saga.getBaseCurrency());
            event.setToCurrency(saga.getQuoteCurrency());
        }

        event.setCreatedAt(Instant.now());
        return event;
    }

    private KafkaConsumer<String, String> subscribeToDlt() {
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ConsumerConfig.GROUP_ID_CONFIG, "wallet-event-dlq-it-" + UUID.randomUUID());
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props);
        consumer.subscribe(List.of(walletEventsTopic + ".DLQ")); //???? + ".DLQ"
        return consumer;
    }

    private Map<String, ConsumerRecord<String, String>> awaitRecords(Duration timeout, String... keys) {
        Set<String> wanted = Set.of(keys);
        Map<String, ConsumerRecord<String, String>> found = new HashMap<>();
        long deadline = System.nanoTime() + timeout.toNanos();

        while (found.size() < wanted.size() && System.nanoTime() < deadline) {
            for (ConsumerRecord<String, String> record : dlqConsumer.poll(Duration.ofMillis(500))) {
                if (wanted.contains(record.key())) {
                    found.put(record.key(), record);
                }
            }
        }
        return found;
    }
}