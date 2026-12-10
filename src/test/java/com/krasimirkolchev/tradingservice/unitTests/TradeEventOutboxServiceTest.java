package com.krasimirkolchev.tradingservice.unitTests;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krasimirkolchev.apicommon.enums.TradeEventType;
import com.krasimirkolchev.apicommon.event.TradeEvent;
import com.krasimirkolchev.tradingservice.enums.TradeSide;
import com.krasimirkolchev.tradingservice.messaging.TradeEventOutboxService;
import com.krasimirkolchev.tradingservice.persistence.OutboxEvent;
import com.krasimirkolchev.tradingservice.persistence.OutboxEventRepository;
import com.krasimirkolchev.tradingservice.persistence.TradeSaga;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static com.krasimirkolchev.tradingservice.common.TradeTestsCommon.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TradeEventOutboxServiceTest {
    @Mock
    private OutboxEventRepository outboxEventRepository;
    @Mock
    private ObjectMapper objectMapper;
    @InjectMocks
    private TradeEventOutboxService outboxService;

    @Test
    void save_serializesEventAndPersistsOutboxEventWithSagaIdAndType() throws JsonProcessingException {
        String payload = "{\"eventId\":event-1}";
        when(objectMapper.writeValueAsString(any(TradeEvent.class))).thenReturn(payload);
        TradeEvent event = createTradeEvent(TradeEventType.TRADE_REQUESTED);

        outboxService.save(event);

        ArgumentCaptor<OutboxEvent> captor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventRepository).saveAndFlush(captor.capture());
        OutboxEvent saved = captor.getValue();

        assertThat(saved.getAggregateId()).isEqualTo(SAGA_ID);
        assertThat(saved.getEventType()).isEqualTo(TradeEventType.TRADE_REQUESTED.name());
        assertThat(saved.getPayload()).isEqualTo(payload);
    }

    @Test
    void save_shouldThrowWhenEventCannotBeSerialized() throws JsonProcessingException {
        when(objectMapper.writeValueAsString(any(TradeEvent.class)))
                .thenThrow(new JsonProcessingException("serialization failed") {});
        TradeEvent event = createTradeEvent(TradeEventType.TRADE_REQUESTED);

        assertThatThrownBy(() -> outboxService.save(event))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Unable to create trade outbox event")
                .hasCauseInstanceOf(JsonProcessingException.class);

        verifyNoInteractions(outboxEventRepository);
    }

    @Test
    void saveTradeRequested_buildsEventWithCorrectTypeAndQuantity() throws JsonProcessingException {
        String payload = "{\"eventId\":event-1}";
        when(objectMapper.writeValueAsString(any(TradeEvent.class))).thenReturn(payload);
        TradeSaga saga = sagaWithAmounts();

        outboxService.saveTradeRequested(saga);

        ArgumentCaptor<TradeEvent> captor = ArgumentCaptor.forClass(TradeEvent.class);
        verify(objectMapper).writeValueAsString(captor.capture());
        TradeEvent built = captor.getValue();

        assertThat(built.getTradeEventType()).isEqualTo(TradeEventType.TRADE_REQUESTED);
        assertThat(built.getSagaId()).isEqualTo(saga.getSagaId());
        assertThat(built.getKeycloakId()).isEqualTo(saga.getKeycloakId());
        assertThat(built.getQuantity()).isEqualByComparingTo(saga.getAmount());
        assertThat(built.getReceivedQty()).isNull();
    }

    @Test
    void saveTradeExecuted_buildsEventWithReceivedQtyFromQuoteQty() throws JsonProcessingException {
        String payload = "{\"eventId\":event-1}";
        when(objectMapper.writeValueAsString(any(TradeEvent.class))).thenReturn(payload);
        TradeSaga saga = sagaWithAmounts();

        outboxService.saveTradeExecuted(saga);

        ArgumentCaptor<TradeEvent> captor = ArgumentCaptor.forClass(TradeEvent.class);
        verify(objectMapper).writeValueAsString(captor.capture());
        TradeEvent built = captor.getValue();

        assertThat(built.getTradeEventType()).isEqualTo(TradeEventType.TRADE_EXECUTED);
        assertThat(built.getQuantity()).isEqualByComparingTo(saga.getQuoteQty());
    }

    @Test
    void saveTradeFailed_buildsEventWithCorrectType() throws JsonProcessingException {
        String payload = "{\"eventId\":event-1}";
        when(objectMapper.writeValueAsString(any(TradeEvent.class))).thenReturn(payload);
        TradeSaga saga = sagaWithAmounts();

        outboxService.saveTradeFailed(saga);

        ArgumentCaptor<TradeEvent> captor = ArgumentCaptor.forClass(TradeEvent.class);
        verify(objectMapper).writeValueAsString(captor.capture());
        TradeEvent built = captor.getValue();

        assertThat(built.getTradeEventType()).isEqualTo(TradeEventType.TRADE_FAILED);
        assertThat(built.getQuantity()).isEqualByComparingTo(saga.getAmount());
    }


    private TradeSaga sagaWithAmounts() {
        TradeSaga saga = createSaga(TradeSide.BUY);
        saga.setQuoteQty(new BigDecimal("21000.00000000"));
        return saga;
    }
}