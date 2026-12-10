package com.krasimirkolchev.tradingservice.unitTests;

import com.krasimirkolchev.apicommon.enums.TradeEventType;
import com.krasimirkolchev.apicommon.event.TradeEvent;
import com.krasimirkolchev.tradingservice.dto.ExchangeOrderResponse;
import com.krasimirkolchev.tradingservice.enums.SagaStatus;
import com.krasimirkolchev.tradingservice.exception.TradeSagaNotFoundException;
import com.krasimirkolchev.tradingservice.messaging.TradeEventOutboxService;
import com.krasimirkolchev.tradingservice.persistence.TradeSaga;
import com.krasimirkolchev.tradingservice.persistence.TradeSagaRepository;
import com.krasimirkolchev.tradingservice.saga.CompensationService;
import com.krasimirkolchev.tradingservice.saga.SagaOrchestratorImpl;
import com.krasimirkolchev.tradingservice.saga.SagaStateMachine;
import com.krasimirkolchev.tradingservice.saga.TradeExecutionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static com.krasimirkolchev.tradingservice.common.TradeTestsCommon.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SagaOrchestratorImplTest {
    @Mock
    private TradeSagaRepository sagaRepository;
    @Mock
    private TradeEventOutboxService outboxService;
    @Mock
    private SagaStateMachine sagaStateMachine;
    @Mock
    private TradeExecutionService tradeExecutionService;
    @Mock
    private CompensationService compensationService;
    @InjectMocks
    private SagaOrchestratorImpl sagaOrchestrator;

    @Test
    void handleWalletEvent_fundsReserved_transitionsSagaToFundsReserved() {
        TradeSaga saga = createSaga(SagaStatus.CREATED);
        when(sagaRepository.findById(SAGA_ID)).thenReturn(Optional.of(saga));

        sagaOrchestrator.handleWalletEvent(createTradeEvent(TradeEventType.FUNDS_RESERVED));

        verify(sagaStateMachine).changeStatus(saga, SagaStatus.FUNDS_RESERVED);
    }

    @Test
    void handleWalletEvent_fundsReservationFailed_setsFailureReasonAndTransitions() {
        TradeSaga saga = createSaga(SagaStatus.CREATED);
        when(sagaRepository.findById(SAGA_ID)).thenReturn(Optional.of(saga));
        TradeEvent event = createTradeEvent(TradeEventType.FUNDS_RESERVATION_FAILED);
        event.setReason("Insufficient funds");

        sagaOrchestrator.handleWalletEvent(event);

        assertThat(saga.getFailureReason()).isEqualTo("Insufficient funds");
        verify(sagaStateMachine).changeStatus(saga, SagaStatus.RESERVATION_FAILED);
    }

    @Test
    void handleWalletEvent_fundsConfirmed_completesTheSaga() {
        TradeSaga saga = createSaga(SagaStatus.AWAITING_SETTLEMENT);
        when(sagaRepository.findById(SAGA_ID)).thenReturn(Optional.of(saga));

        sagaOrchestrator.handleWalletEvent(createTradeEvent(TradeEventType.FUNDS_CONFIRMED));

        verify(sagaStateMachine).changeStatus(saga, SagaStatus.COMPLETED);
    }

    @Test
    void handleWalletEvent_fundsReleased_marksSagaCompensated() {
        TradeSaga saga = createSaga(SagaStatus.WAITING_COMPENSATION_CONFIRMATION);
        when(sagaRepository.findById(SAGA_ID)).thenReturn(Optional.of(saga));

        sagaOrchestrator.handleWalletEvent(createTradeEvent(TradeEventType.FUNDS_RELEASED));

        verify(sagaStateMachine).changeStatus(saga, SagaStatus.COMPENSATED);
    }

    @Test
    void handleWalletEvent_unsupportedEventType_throwsIllegalArgumentException() {
        assertThatThrownBy(() -> sagaOrchestrator.handleWalletEvent(createTradeEvent(TradeEventType.TRADE_REQUESTED)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void handleWalletEvent_sagaNotFound_throwsTradeSagaNotFoundException() {
        when(sagaRepository.findById(SAGA_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> sagaOrchestrator.handleWalletEvent(createTradeEvent(TradeEventType.FUNDS_RESERVED)))
                .isInstanceOf(TradeSagaNotFoundException.class);
    }

    @Test
    void executeTrade_sagaNotFound_throwsException() {
        when(sagaRepository.findById(SAGA_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> sagaOrchestrator.executeTrade(SAGA_ID))
                .isInstanceOf(TradeSagaNotFoundException.class);
    }

    @Test
    void executeTrade_delegatesToTradeExecutionService() {
        TradeSaga saga = createSaga(SagaStatus.EXECUTION_CLAIMED);
        when(sagaRepository.findById(SAGA_ID)).thenReturn(Optional.of(saga));

        sagaOrchestrator.executeTrade(SAGA_ID);

        verify(tradeExecutionService).executeTrade(saga);
        verifyNoInteractions(compensationService);
    }

    @Test
    void executeTrade_exceptionDuringExecution_marksExecutionFailedAndCompensates() {
        TradeSaga saga = createSaga(SagaStatus.EXECUTION_CLAIMED);
        when(sagaRepository.findById(SAGA_ID)).thenReturn(Optional.of(saga));
        doThrow(new RuntimeException("exchange unreachable"))
                .when(tradeExecutionService).executeTrade(saga);

        sagaOrchestrator.executeTrade(SAGA_ID);

        assertThat(saga.getFailureReason()).isEqualTo("exchange unreachable");
        verify(sagaStateMachine).changeStatus(saga, SagaStatus.EXECUTION_FAILED);
        verify(compensationService).compensate(saga);
    }

    @Test
    void claimExecution_repositoryReportsOneRowUpdated_returnsTrue() {
        when(sagaRepository.claimExecution(SAGA_ID, SagaStatus.FUNDS_RESERVED, SagaStatus.EXECUTION_CLAIMED))
                .thenReturn(1);

        boolean claimed = sagaOrchestrator.claimExecution(SAGA_ID);

        assertThat(claimed).isTrue();
    }

    @Test
    void claimExecution_repositoryReportsNoRowsUpdated_returnsFalse() {
        when(sagaRepository.claimExecution(SAGA_ID, SagaStatus.FUNDS_RESERVED, SagaStatus.EXECUTION_CLAIMED))
                .thenReturn(0);

        boolean claimed = sagaOrchestrator.claimExecution(SAGA_ID);

        assertThat(claimed).isFalse();
    }

    @Test
    void saveExecutionResult_setsQuantitiesTransitionsAndPublishes() {
        TradeSaga saga = createSaga(SagaStatus.EXECUTING);
        ExchangeOrderResponse response = mock(ExchangeOrderResponse.class);
        when(response.getExecutedQty()).thenReturn(BigDecimal.valueOf(0.5));
        when(response.getQuoteQty()).thenReturn(BigDecimal.valueOf(21000));

        sagaOrchestrator.saveExecutionResult(saga, response);

        assertThat(saga.getExecutedQty()).isEqualByComparingTo(BigDecimal.valueOf(0.5));
        assertThat(saga.getQuoteQty()).isEqualByComparingTo(BigDecimal.valueOf(21000));
        verify(sagaStateMachine).changeStatus(saga, SagaStatus.AWAITING_SETTLEMENT);
        verify(outboxService).saveTradeExecuted(saga);
    }

    @Test
    void completeSaga_transitionsToCompleted() {
        TradeSaga saga = createSaga(SagaStatus.AWAITING_SETTLEMENT);

        sagaOrchestrator.completeSaga(saga);

        verify(sagaStateMachine).changeStatus(saga, SagaStatus.COMPLETED);
    }

    @Test
    void markExecutionFailed_setsReasonTransitionsAndTriggersCompensation() {
        TradeSaga saga = createSaga(SagaStatus.EXECUTING);

        sagaOrchestrator.markExecutionFailed(saga, "order rejected");

        assertThat(saga.getFailureReason()).isEqualTo("order rejected");
        verify(sagaStateMachine).changeStatus(saga, SagaStatus.EXECUTION_FAILED);
        verify(compensationService).compensate(saga);
    }
}