package com.krasimirkolchev.tradingservice.integrationTests;

import com.krasimirkolchev.apicommon.enums.TradeEventType;
import com.krasimirkolchev.apicommon.event.TradeEvent;
import com.krasimirkolchev.tradingservice.messaging.TradeEventOutboxService;
import com.krasimirkolchev.tradingservice.persistence.OutboxEvent;
import com.krasimirkolchev.tradingservice.persistence.TradeSaga;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.UUID;

import static com.krasimirkolchev.tradingservice.common.TradeTestsCommon.buildSaga;
import static org.assertj.core.api.Assertions.assertThat;

class TradeEventOutboxServiceIntegrationTest extends BaseIntegrationTest {
    @Autowired
    private TradeEventOutboxService tradeEventOutboxService;

    @Test
    void saveTradeRequested_persistsOutboxEventWithRoundTrippablePayload() throws Exception {
        TradeSaga saga = buildSaga(UUID.randomUUID().toString(), "21000.00000000");

        tradeEventOutboxService.saveTradeRequested(saga);

        List<OutboxEvent> events = outboxEventRepository.findAll();
        assertThat(events).hasSize(1);
        OutboxEvent stored = events.get(0);

        assertThat(stored.getAggregateId()).isEqualTo(saga.getSagaId());
        assertThat(stored.getEventType()).isEqualTo(TradeEventType.TRADE_REQUESTED.name());
        assertThat(stored.isPublished()).isFalse();
        assertThat(stored.isProcessing()).isFalse();

        TradeEvent roundTripped = objectMapper.readValue(stored.getPayload(), TradeEvent.class);
        assertThat(roundTripped.getSagaId()).isEqualTo(saga.getSagaId());
        assertThat(roundTripped.getTradeEventType()).isEqualTo(TradeEventType.TRADE_REQUESTED);
        assertThat(roundTripped.getKeycloakId()).isEqualTo(saga.getKeycloakId());
        assertThat(roundTripped.getQuantity()).isEqualByComparingTo(saga.getAmount());
        assertThat(roundTripped.getReceivedQty()).isNull();
        assertThat(roundTripped.getCreatedAt()).isNotNull();
    }

    @Test
    void saveTradeExecuted_persistsPayloadWithReceivedQtyFromQuoteQty() throws Exception {
        TradeSaga saga = buildSaga(UUID.randomUUID().toString(), "21000.00000000");

        tradeEventOutboxService.saveTradeExecuted(saga);

        OutboxEvent stored = outboxEventRepository.findAll().get(0);
        assertThat(stored.getEventType()).isEqualTo(TradeEventType.TRADE_EXECUTED.name());

        TradeEvent storedPayload = objectMapper.readValue(stored.getPayload(), TradeEvent.class);
        assertThat(storedPayload.getTradeEventType()).isEqualTo(TradeEventType.TRADE_EXECUTED);
        assertThat(storedPayload.getQuantity()).isEqualByComparingTo(saga.getQuoteQty());
    }

    @Test
    void saveTradeFailed_persistsPayloadWithCorrectType() throws Exception {
        TradeSaga saga = buildSaga(UUID.randomUUID().toString(), "21000.00000000");

        tradeEventOutboxService.saveTradeFailed(saga);

        OutboxEvent stored = outboxEventRepository.findAll().get(0);
        assertThat(stored.getEventType()).isEqualTo(TradeEventType.TRADE_FAILED.name());

        TradeEvent roundTripped = objectMapper.readValue(stored.getPayload(), TradeEvent.class);
        assertThat(roundTripped.getTradeEventType()).isEqualTo(TradeEventType.TRADE_FAILED);
    }

    @Test
    void save_calledTwiceForSameSaga_generatesDistinctEventIdsAndBothPersist() throws Exception {
        TradeSaga saga = buildSaga(UUID.randomUUID().toString(), "21000.00000000");

        tradeEventOutboxService.saveTradeRequested(saga);
        tradeEventOutboxService.saveTradeRequested(saga);

        List<OutboxEvent> events = outboxEventRepository.findAll();
        assertThat(events).hasSize(2);

        TradeEvent first = objectMapper.readValue(events.get(0).getPayload(), TradeEvent.class);
        TradeEvent second = objectMapper.readValue(events.get(1).getPayload(), TradeEvent.class);
        assertThat(first.getEventId()).isNotEqualTo(second.getEventId());
    }
}