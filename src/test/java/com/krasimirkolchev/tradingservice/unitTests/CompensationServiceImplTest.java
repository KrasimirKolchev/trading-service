package com.krasimirkolchev.tradingservice.unitTests;

import com.krasimirkolchev.tradingservice.enums.SagaStatus;
import com.krasimirkolchev.tradingservice.messaging.TradeEventOutboxService;
import com.krasimirkolchev.tradingservice.persistence.TradeSaga;
import com.krasimirkolchev.tradingservice.persistence.TradeSagaRepository;
import com.krasimirkolchev.tradingservice.saga.CompensationServiceImpl;
import com.krasimirkolchev.tradingservice.saga.SagaStateMachine;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static com.krasimirkolchev.tradingservice.common.TradeTestsCommon.createSaga;
import static com.krasimirkolchev.tradingservice.enums.SagaStatus.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CompensationServiceImplTest {
    @Mock
    private SagaStateMachine sagaStateMachine;
    @Mock
    private TradeEventOutboxService outboxService;
    @Mock
    private TradeSagaRepository sagaRepository;
    @InjectMocks
    private CompensationServiceImpl compensationService;

    @ParameterizedTest
    @EnumSource(value = SagaStatus.class, names = {"WAITING_COMPENSATION_CONFIRMATION", "COMPENSATED"})
    void compensate_alreadyInTerminalCompensationState_isNoOp(SagaStatus status) {
        TradeSaga saga = createSaga(status);
        when(sagaRepository.findByIdForUpdate(anyString())).thenReturn(Optional.of(saga));

        compensationService.compensate(saga);

        verifyNoInteractions(sagaStateMachine);
        verifyNoInteractions(outboxService);
    }

    @ParameterizedTest
    @EnumSource(value = SagaStatus.class,
            names = {"FUNDS_RESERVED", "EXECUTION_CLAIMED", "PRICE_VALIDATED", "EXECUTION_FAILED", "STALE_PRICE"})
    void compensate_fromCompensableState_transitionsThroughCompensatingThenPublishesThenWaits(SagaStatus fromStatus) {
        TradeSaga saga = createSaga(fromStatus);
        when(sagaRepository.findByIdForUpdate(anyString())).thenReturn(Optional.of(saga));

        compensationService.compensate(saga);

        InOrder inOrder = inOrder(sagaStateMachine, outboxService);
        inOrder.verify(sagaStateMachine).changeStatus(saga, COMPENSATING);
        inOrder.verify(outboxService).saveTradeFailed(saga);
        inOrder.verify(sagaStateMachine).changeStatus(saga, WAITING_COMPENSATION_CONFIRMATION);
        inOrder.verifyNoMoreInteractions();
    }

    @Test
    void compensate_publishesExactlyOneTradeFailedEvent() {
        TradeSaga saga = createSaga(FUNDS_RESERVED);
        when(sagaRepository.findByIdForUpdate(anyString())).thenReturn(Optional.of(saga));

        compensationService.compensate(saga);

        verify(outboxService, times(1)).saveTradeFailed(saga);
    }
}