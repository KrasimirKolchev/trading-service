package com.krasimirkolchev.tradingservice.unitTests;

import com.krasimirkolchev.tradingservice.enums.SagaStatus;
import com.krasimirkolchev.tradingservice.exception.InvalidSagaTransitionException;
import com.krasimirkolchev.tradingservice.persistence.TradeSaga;
import com.krasimirkolchev.tradingservice.persistence.TradeSagaRepository;
import com.krasimirkolchev.tradingservice.saga.SagaStateMachineImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.stream.Stream;

import static com.krasimirkolchev.tradingservice.common.TradeTestsCommon.createSaga;
import static com.krasimirkolchev.tradingservice.enums.SagaStatus.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SagaStateMachineImplTest {
    @Mock
    private TradeSagaRepository sagaRepository;
    @InjectMocks
    private SagaStateMachineImpl sagaStateMachine;

    static Stream<Arguments> validTransitions() {
        return Stream.of(
                Arguments.of(CREATED, FUNDS_RESERVED),
                Arguments.of(CREATED, RESERVATION_FAILED),
                Arguments.of(FUNDS_RESERVED, EXECUTION_CLAIMED),
                Arguments.of(FUNDS_RESERVED, COMPENSATING),
                Arguments.of(EXECUTION_CLAIMED, PRICE_VALIDATED),
                Arguments.of(EXECUTION_CLAIMED, COMPENSATING),
                Arguments.of(EXECUTION_CLAIMED, STALE_PRICE),
                Arguments.of(EXECUTION_CLAIMED, EXECUTION_FAILED),
                Arguments.of(PRICE_VALIDATED, EXECUTING),
                Arguments.of(PRICE_VALIDATED, COMPENSATING),
                Arguments.of(EXECUTING, AWAITING_SETTLEMENT),
                Arguments.of(EXECUTING, EXECUTION_FAILED),
                Arguments.of(EXECUTING, COMPENSATING),
                Arguments.of(AWAITING_SETTLEMENT, COMPLETED),
                Arguments.of(AWAITING_SETTLEMENT, COMPENSATING),
                Arguments.of(EXECUTION_FAILED, COMPENSATING),
                Arguments.of(STALE_PRICE, COMPENSATING),
                Arguments.of(COMPENSATING, WAITING_COMPENSATION_CONFIRMATION),
                Arguments.of(COMPENSATING, COMPENSATED),
                Arguments.of(WAITING_COMPENSATION_CONFIRMATION, COMPENSATED)
        );
    }

    static Stream<Arguments> invalidTransitions() {
        return Stream.of(
                Arguments.of(CREATED, EXECUTING),
                Arguments.of(CREATED, COMPLETED),
                Arguments.of(FUNDS_RESERVED, PRICE_VALIDATED),
                Arguments.of(EXECUTING, COMPLETED),
                Arguments.of(AWAITING_SETTLEMENT, EXECUTION_FAILED),
                Arguments.of(COMPLETED, COMPENSATING),
                Arguments.of(COMPENSATED, COMPENSATING)
        );
    }

    @ParameterizedTest
    @MethodSource("validTransitions")
    void changeStatus_validTransition_updatesStatusAndPersists(SagaStatus fromStatus, SagaStatus toStatus) {
        TradeSaga saga = createSaga(fromStatus);
        when(sagaRepository.saveAndFlush(saga)).thenReturn(saga);

        sagaStateMachine.changeStatus(saga, toStatus);

        assertThat(saga.getSagaStatus()).isEqualTo(toStatus);
        assertThat(saga.getUpdatedAt()).isAfter(Instant.EPOCH);
        verify(sagaRepository).saveAndFlush(saga);
    }

    @ParameterizedTest
    @MethodSource("invalidTransitions")
    void changeStatus_invalidTransition_throwsAndDoesNotPersist(SagaStatus fromStatus, SagaStatus toStatus) {
        TradeSaga saga = createSaga(fromStatus);

        assertThatThrownBy(() -> sagaStateMachine.changeStatus(saga, toStatus))
                .isInstanceOf(InvalidSagaTransitionException.class);

        assertThat(saga.getSagaStatus()).isEqualTo(fromStatus);
        verifyNoInteractions(sagaRepository);
    }

    @Test
    void changeStatus_terminalStateCompensated_rejectsAnyTransition() {
        TradeSaga saga = createSaga(COMPENSATED);

        assertThatThrownBy(() -> sagaStateMachine.changeStatus(saga, COMPLETED))
                .isInstanceOf(InvalidSagaTransitionException.class);
        verifyNoInteractions(sagaRepository);
    }

    @Test
    void changeStatus_terminalStateCompleted_rejectsAnyTransition() {
        TradeSaga saga = createSaga(COMPLETED);

        assertThatThrownBy(() -> sagaStateMachine.changeStatus(saga, COMPENSATING))
                .isInstanceOf(InvalidSagaTransitionException.class);
        verifyNoInteractions(sagaRepository);
    }
}