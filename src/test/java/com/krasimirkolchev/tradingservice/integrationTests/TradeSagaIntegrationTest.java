package com.krasimirkolchev.tradingservice.integrationTests;

import com.krasimirkolchev.apicommon.dto.ConversionRequest;
import com.krasimirkolchev.apicommon.dto.ConversionResponse;
import com.krasimirkolchev.apicommon.enums.RateStatus;
import com.krasimirkolchev.apicommon.enums.TradeEventType;
import com.krasimirkolchev.apicommon.event.TradeEvent;
import com.krasimirkolchev.tradingservice.client.ExchangeClient;
import com.krasimirkolchev.tradingservice.dto.ExchangeOrderResponse;
import com.krasimirkolchev.tradingservice.dto.TradeResponse;
import com.krasimirkolchev.tradingservice.enums.SagaStatus;
import com.krasimirkolchev.tradingservice.messaging.OutboxPublisher;
import com.krasimirkolchev.tradingservice.persistence.OutboxEvent;
import com.krasimirkolchev.tradingservice.persistence.TradeSaga;

import com.krasimirkolchev.tradingservice.service.RatesServiceImpl;
import com.krasimirkolchev.tradingservice.saga.TradeExecutionScheduler;
import com.krasimirkolchev.tradingservice.service.TradeService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static com.krasimirkolchev.tradingservice.common.TradeTestsCommon.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class TradeSagaIntegrationTest extends BaseIntegrationTest {
    @Autowired
    private TradeService tradeService;
    @Autowired
    private OutboxPublisher outboxPublisher;
    @Autowired
    private TradeExecutionScheduler tradeExecutionScheduler;
    @Autowired
    private KafkaTemplate<String, Object> kafkaTemplate;
    @MockitoSpyBean(name = "OKXClient")
    private ExchangeClient exchangeClient;
    @MockitoBean
    private RatesServiceImpl ratesService;
    @Value("${spring.kafka.topics.wallet-events}")
    private String walletEventsTopic;

    @Test
    void reservationSucceedsPath_reservedThenExecutedThenConfirmed_completesTheSaga() {
        TradeResponse response = tradeService.executeTrade(createTradeRequest(), KEYCLOAK_ID);
        String sagaId = response.sagaId();

        assertThat(sagaRepository.findById(sagaId).orElseThrow().getSagaStatus()).isEqualTo(SagaStatus.CREATED);
        assertThat(outboxEventRepository.findAll()).hasSize(1);

        outboxPublisher.publish();

        await().atMost(Duration.ofSeconds(10))
                .pollInterval(500, TimeUnit.MILLISECONDS)
                .untilAsserted(() -> assertThat(outboxEventRepository.findAll().get(0).isPublished()).isTrue());

        simulateWalletEvent(TradeEventType.FUNDS_RESERVED, sagaId);
        awaitSagaStatus(sagaId, SagaStatus.FUNDS_RESERVED);

        when(ratesService.convert(any(ConversionRequest.class), anyString())).thenReturn(freshConversionResponse());
        ExchangeOrderResponse successfulOrder = successfulOrderResponse();
        when(exchangeClient.placeMarketOrder(
                BASE_CURRENCY,
                QUOTE_CURRENCY,
                "BUY",
                0.50000000,
                sagaId)).thenReturn(successfulOrder);

        tradeExecutionScheduler.executePendingTrades();

        TradeSaga afterExecution = sagaRepository.findById(sagaId).orElseThrow();
        assertThat(afterExecution.getSagaStatus()).isEqualTo(SagaStatus.AWAITING_SETTLEMENT);
        assertThat(afterExecution.getExecutedQty()).isEqualByComparingTo(new BigDecimal("0.50000000"));

        List<OutboxEvent> events = outboxEventRepository.findAll();
        assertThat(events).hasSize(2);
        OutboxEvent tradeExecutedEvent = events.stream()
                .filter(e -> e.getEventType().equals("TRADE_EXECUTED"))
                .findFirst().orElseThrow();
        assertThat(tradeExecutedEvent.isPublished()).isFalse();

        outboxPublisher.publish();
        await()
                .atMost(10, TimeUnit.SECONDS)
                .untilAsserted(() ->
                        assertThat(outboxEventRepository
                                .findById(tradeExecutedEvent.getId()).orElseThrow().isPublished()).isTrue());
        // simulate wallet-service's response to TRADE_EXECUTED
        simulateWalletEvent(TradeEventType.FUNDS_CONFIRMED, sagaId);
        awaitSagaStatus(sagaId, SagaStatus.COMPLETED);
    }

    @Test
    void reservationFailedPath_endsAtReservationFailedWithoutAttemptingExecution() {
        TradeResponse response = tradeService.executeTrade(createTradeRequest(), KEYCLOAK_ID);
        String sagaId = response.sagaId();

        outboxPublisher.publish();
        simulateWalletEvent(TradeEventType.FUNDS_RESERVATION_FAILED, sagaId, "Insufficient funds");

        awaitSagaStatus(sagaId, SagaStatus.RESERVATION_FAILED);

        TradeSaga saga = sagaRepository.findById(sagaId).orElseThrow();
        assertThat(saga.getFailureReason()).isEqualTo("Insufficient funds");

        // FUNDS_RESERVATION_FAILED isn't in TradeExecutionScheduler's query
        // (only FUNDS_RESERVED is), so a manual call here is a redundant safety
        // check that execution truly never gets attempted for this saga.
        tradeExecutionScheduler.executePendingTrades();
        assertThat(sagaRepository.findById(sagaId).orElseThrow().getSagaStatus())
                .isEqualTo(SagaStatus.RESERVATION_FAILED);
    }

    @Test
    void executionFailedPath_compensatesAndReachesCompensatedAfterFundsReleased() {
        TradeResponse response = tradeService.executeTrade(createTradeRequest(), KEYCLOAK_ID);
        String sagaId = response.sagaId();

        outboxPublisher.publish();
        simulateWalletEvent(TradeEventType.FUNDS_RESERVED, sagaId);
        awaitSagaStatus(sagaId, SagaStatus.FUNDS_RESERVED);

        when(ratesService.convert(any(ConversionRequest.class), anyString())).thenReturn(freshConversionResponse());
        ExchangeOrderResponse failedOrder = failedOrderResponse();
        when(exchangeClient.placeMarketOrder(
                BASE_CURRENCY,
                QUOTE_CURRENCY,
                "BUY",
                0.50000000,
                sagaId))
                .thenReturn(failedOrder);

        tradeExecutionScheduler.executePendingTrades();

        // markExecutionFailed: EXECUTING -> EXECUTION_FAILED, then compensate():
        // EXECUTION_FAILED -> COMPENSATING -> WAITING_COMPENSATION_CONFIRMATION,
        // publishing TRADE_FAILED to the outbox along the way.
        TradeSaga afterFailure = sagaRepository.findById(sagaId).orElseThrow();
        assertThat(afterFailure.getSagaStatus()).isEqualTo(SagaStatus.WAITING_COMPENSATION_CONFIRMATION);

        List<OutboxEvent> events = outboxEventRepository.findAll();
        OutboxEvent tradeFailedEvent = events.stream()
                .filter(e -> e.getEventType().equals("TRADE_FAILED"))
                .findFirst().orElseThrow();

        outboxPublisher.publish();
        await().atMost(5, TimeUnit.SECONDS)
                .untilAsserted(() ->
                        assertThat(outboxEventRepository.findById(tradeFailedEvent.getId()).orElseThrow()
                                .isPublished()).isTrue());

        // simulate wallet-service releasing the reserved funds in response to TRADE_FAILED
        simulateWalletEvent(TradeEventType.FUNDS_RELEASED, sagaId);
        awaitSagaStatus(sagaId, SagaStatus.COMPENSATED);
    }

    private void simulateWalletEvent(TradeEventType type, String sagaId) {
        TradeEvent event = new TradeEvent();
        event.setEventId(UUID.randomUUID().toString());
        event.setSagaId(sagaId);
        event.setTradeEventType(type);
        event.setCreatedAt(Instant.now());
        kafkaTemplate.send(walletEventsTopic, sagaId, event);
    }

    private void simulateWalletEvent(TradeEventType type, String sagaId, String reason) {
        TradeEvent event = new TradeEvent();
        event.setEventId(UUID.randomUUID().toString());
        event.setSagaId(sagaId);
        event.setTradeEventType(type);
        event.setReason(reason);
        event.setCreatedAt(Instant.now());
        kafkaTemplate.send(walletEventsTopic, sagaId, event);
    }

    private ConversionResponse freshConversionResponse() {
        return new ConversionResponse(
                "USDT",
                "BTC",
                new BigDecimal("0.50000000"),
                new BigDecimal("0.00002381"),
                new BigDecimal("0.00001190"),
                RateStatus.FRESH,
                Instant.now(),
                "okx");
    }

    private void awaitSagaStatus(String sagaId, SagaStatus expected) {
        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> {
                    TradeSaga updated = sagaRepository.findById(sagaId).orElseThrow();
                    assertThat(updated.getSagaStatus()).isEqualTo(expected);
                });
    }
}