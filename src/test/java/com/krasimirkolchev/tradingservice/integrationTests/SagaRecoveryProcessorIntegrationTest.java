package com.krasimirkolchev.tradingservice.integrationTests;

import com.krasimirkolchev.tradingservice.client.ExchangeClient;
import com.krasimirkolchev.tradingservice.client.ExchangeClientRegistry;
import com.krasimirkolchev.tradingservice.dto.ExchangeOrderResponse;
import com.krasimirkolchev.tradingservice.enums.SagaStatus;
import com.krasimirkolchev.tradingservice.enums.TradeSide;
import com.krasimirkolchev.tradingservice.persistence.OutboxEvent;
import com.krasimirkolchev.tradingservice.persistence.TradeSaga;
import com.krasimirkolchev.tradingservice.saga.CompensationService;
import com.krasimirkolchev.tradingservice.saga.SagaRecoveryProcessor;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.math.BigDecimal;
import java.util.List;

import static com.krasimirkolchev.tradingservice.common.TradeTestsCommon.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class SagaRecoveryProcessorIntegrationTest extends BaseIntegrationTest {
    @Autowired
    private SagaRecoveryProcessor recoveryProcessor;
    @Autowired
    private ExchangeClientRegistry exchangeClientRegistry;
    @Autowired
    private CompensationService compensationService;
    @MockitoSpyBean(name = "OKXClient")
    private ExchangeClient exchangeClient;

    @Test
    void recoverSaga_executingWithSuccessfulOrder_transitionsToAwaitingSettlementAndQueuesOutboxEvent() {
        TradeSaga saga = sagaRepository.saveAndFlush(buildSaga(SagaStatus.EXECUTING, TradeSide.BUY, "okx"));
        ExchangeOrderResponse response = successfulOrderResponse();
        doReturn(response).when(exchangeClient).getOrder(anyString(), anyString(), anyLong(), anyString());

        recoveryProcessor.recoverSaga(saga.getSagaId());

        TradeSaga updated = sagaRepository.findById(saga.getSagaId()).orElseThrow();
        assertThat(updated.getSagaStatus()).isEqualTo(SagaStatus.AWAITING_SETTLEMENT);
        assertThat(updated.getExecutedQty()).isEqualByComparingTo(new BigDecimal("0.50000000"));
        assertThat(updated.getQuoteQty()).isEqualByComparingTo(new BigDecimal("21000.00000000"));

        List<OutboxEvent> events = outboxEventRepository.findAll();
        assertThat(events).hasSize(1);
        assertThat(events.get(0).getEventType()).isEqualTo("TRADE_EXECUTED");
        assertThat(events.get(0).getAggregateId()).isEqualTo(saga.getSagaId());
    }

    @Test
    void recoverSaga_executingWithFailedOrder_transitionsThroughExecutionFailedToWaitingCompensationConfirmation() {
        TradeSaga saga = sagaRepository.saveAndFlush(buildSaga(SagaStatus.EXECUTING, TradeSide.BUY, "okx"));
        ExchangeOrderResponse response = failedOrderResponse();
        doReturn(response).when(exchangeClient).getOrder(anyString(), anyString(), anyLong(), anyString());

        recoveryProcessor.recoverSaga(saga.getSagaId());

        verify(exchangeClient).getOrder(anyString(), anyString(), anyLong(), anyString());

        TradeSaga updated = sagaRepository.findById(saga.getSagaId()).orElseThrow();
        assertThat(updated.getSagaStatus()).isEqualTo(SagaStatus.WAITING_COMPENSATION_CONFIRMATION);
        assertThat(updated.getFailureReason()).isEqualTo("Exchange order failed: CANCELED");

        List<OutboxEvent> events = outboxEventRepository.findAll();
        assertThat(events).hasSize(1);
        assertThat(events.get(0).getEventType()).isEqualTo("TRADE_FAILED");
    }

    @Test
    void recoverSaga_executingWithNullOrderResponse_compensatesAndTransitionsToWaitingCompensationConfirmation() {
        TradeSaga saga = sagaRepository.saveAndFlush(buildSaga(SagaStatus.EXECUTING, TradeSide.BUY, "okx"));
        doReturn(null).when(exchangeClient).getOrder(anyString(), anyString(), anyLong(), anyString());

        recoveryProcessor.recoverSaga(saga.getSagaId());

        TradeSaga updated = sagaRepository.findById(saga.getSagaId()).orElseThrow();
        assertThat(updated.getSagaStatus()).isEqualTo(SagaStatus.WAITING_COMPENSATION_CONFIRMATION);

        List<OutboxEvent> events = outboxEventRepository.findAll();
        assertThat(events).hasSize(1);
        assertThat(events.get(0).getEventType()).isEqualTo("TRADE_FAILED");
    }

    @Test
    void recoverSaga_awaitingSettlementWithSuccessfulOrder_leavesSagaUnchangedAndDoesNotRepublish() {
        TradeSaga saga = sagaRepository.saveAndFlush(buildSaga(SagaStatus.AWAITING_SETTLEMENT, TradeSide.BUY, "okx"));
        ExchangeOrderResponse response = successfulOrderResponse();
        doReturn(response).when(exchangeClient).getOrder(anyString(), anyString(), anyLong(), anyString());

        recoveryProcessor.recoverSaga(saga.getSagaId());

        TradeSaga updated = sagaRepository.findById(saga.getSagaId()).orElseThrow();
        assertThat(updated.getSagaStatus()).isEqualTo(SagaStatus.AWAITING_SETTLEMENT);
        assertThat(outboxEventRepository.findAll()).isEmpty();
    }

    @Test
    void recoverSaga_awaitingSettlementWithNullOrderResponse_compensatesAndTransitionsToWaitingCompensationConfirmation() {
        TradeSaga saga = sagaRepository.saveAndFlush(buildSaga(SagaStatus.AWAITING_SETTLEMENT, TradeSide.BUY, "okx"));
        doReturn(null).when(exchangeClient).getOrder(anyString(), anyString(), anyLong(), anyString());

        recoveryProcessor.recoverSaga(saga.getSagaId());

        TradeSaga updated = sagaRepository.findById(saga.getSagaId()).orElseThrow();
        assertThat(updated.getSagaStatus()).isEqualTo(SagaStatus.WAITING_COMPENSATION_CONFIRMATION);

        List<OutboxEvent> events = outboxEventRepository.findAll();
        assertThat(events).hasSize(1);
        assertThat(events.get(0).getEventType()).isEqualTo("TRADE_FAILED");
    }

    @Test
    void recoverSaga_awaitingSettlementWithUnsuccessfulOrder_compensatesAndTransitionsToWaitingCompensationConfirmation() {
        TradeSaga saga = sagaRepository.saveAndFlush(buildSaga(SagaStatus.AWAITING_SETTLEMENT, TradeSide.BUY, "okx"));
        ExchangeOrderResponse response = failedOrderResponse();
        doReturn(response).when(exchangeClient).getOrder(anyString(), anyString(), anyLong(), anyString());

        recoveryProcessor.recoverSaga(saga.getSagaId());

        TradeSaga updated = sagaRepository.findById(saga.getSagaId()).orElseThrow();
        assertThat(updated.getSagaStatus()).isEqualTo(SagaStatus.WAITING_COMPENSATION_CONFIRMATION);

        List<OutboxEvent> events = outboxEventRepository.findAll();
        assertThat(events).hasSize(1);
        assertThat(events.get(0).getEventType()).isEqualTo("TRADE_FAILED");
    }

    @Test
    void recoverSaga_fundsReserved_compensatesWithoutCallingExchange() {
        TradeSaga saga = sagaRepository.saveAndFlush(buildSaga(SagaStatus.FUNDS_RESERVED, TradeSide.BUY, "okx"));

        recoveryProcessor.recoverSaga(saga.getSagaId());

        TradeSaga updated = sagaRepository.findById(saga.getSagaId()).orElseThrow();
        assertThat(updated.getSagaStatus()).isEqualTo(SagaStatus.WAITING_COMPENSATION_CONFIRMATION);

        verifyNoInteractions(exchangeClient);
        assertThat(outboxEventRepository.findAll()).hasSize(1);
        assertThat(outboxEventRepository.findAll().get(0).getEventType()).isEqualTo("TRADE_FAILED");
    }

    @Test
    void recoverSaga_sagaNotFound_throwsTradeSagaNotFoundException() {
        assertThatThrownBy(() -> recoveryProcessor.recoverSaga("nonexistent-saga-id"))
                .isInstanceOf(com.krasimirkolchev.tradingservice.exception.TradeSagaNotFoundException.class);
    }

    @Test
    void recoverExecution_queriesExchangeUsingTradingPairSymbolNotSagaId() {
        TradeSaga saga = sagaRepository.saveAndFlush(buildSaga(SagaStatus.EXECUTING, TradeSide.BUY, "okx"));
        ExchangeOrderResponse response = successfulOrderResponse();
        doReturn(response).when(exchangeClient).getOrder(anyString(), anyString(), anyLong(), anyString());

        recoveryProcessor.recoverSaga(saga.getSagaId());

        verify(exchangeClient)
                .getOrder("BTC", "USDT", saga.getExchangeOrderId(), saga.getClientOrderId());
    }

    @Test
    void compensate_calledTwice_createsOnlyOneTradeFailedEvent() {
        TradeSaga saga = sagaRepository.saveAndFlush(
                buildSaga(SagaStatus.FUNDS_RESERVED, TradeSide.BUY, "okx"));

        compensationService.compensate(saga);

        TradeSaga updated = sagaRepository.findById(saga.getSagaId()).orElseThrow();

        assertThat(updated.getSagaStatus())
                .isEqualTo(SagaStatus.WAITING_COMPENSATION_CONFIRMATION);

        compensationService.compensate(updated);

        assertThat(sagaRepository.findById(saga.getSagaId()).orElseThrow().getSagaStatus())
                .isEqualTo(SagaStatus.WAITING_COMPENSATION_CONFIRMATION);

        List<OutboxEvent> events = outboxEventRepository.findAll();

        assertThat(events).hasSize(1);
        assertThat(events.get(0).getEventType()).isEqualTo("TRADE_FAILED");
    }

    @Test
    void compensate_alreadyCompensated_doesNotCreateAnotherEvent() {
        TradeSaga saga = buildSaga(
                SagaStatus.FUNDS_RESERVED,
                TradeSide.BUY,
                "okx"
        );

        saga.setSagaStatus(SagaStatus.COMPENSATED);
        sagaRepository.saveAndFlush(saga);

        compensationService.compensate(saga);

        assertThat(sagaRepository.findAll()).hasSize(1);
        assertThat(sagaRepository.findById(saga.getSagaId()).orElseThrow().getSagaStatus()).isEqualTo(SagaStatus.COMPENSATED);
        assertThat(outboxEventRepository.findAll()).isEmpty();
    }
}