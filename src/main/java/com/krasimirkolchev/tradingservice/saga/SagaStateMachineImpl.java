package com.krasimirkolchev.tradingservice.saga;

import com.krasimirkolchev.tradingservice.enums.SagaStatus;
import com.krasimirkolchev.tradingservice.exception.InvalidSagaTransitionException;
import com.krasimirkolchev.tradingservice.persistence.TradeSaga;
import com.krasimirkolchev.tradingservice.persistence.TradeSagaRepository;
import lombok.NonNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

import static com.krasimirkolchev.tradingservice.enums.SagaStatus.*;

@Service
public class SagaStateMachineImpl implements SagaStateMachine {
    private final TradeSagaRepository sagaRepository;

    @Autowired
    public SagaStateMachineImpl(TradeSagaRepository sagaRepository) {
        this.sagaRepository = sagaRepository;
    }

    @Override
    @Transactional
    public void changeStatus(TradeSaga saga, SagaStatus newStatus) {
        if (!isValidState(saga.getSagaStatus(), newStatus)) {
            throw new InvalidSagaTransitionException(saga.getSagaStatus().toString(), newStatus.toString());
        }
        saga.setSagaStatus(newStatus);
        saga.setUpdatedAt(Instant.now());
        sagaRepository.saveAndFlush(saga);
    }

    private boolean isValidState(@NonNull SagaStatus currentStatus, SagaStatus newStatus) {
        return switch (currentStatus) {

            case CREATED -> newStatus == FUNDS_RESERVED || newStatus == RESERVATION_FAILED;

            case FUNDS_RESERVED -> newStatus == EXECUTION_CLAIMED || newStatus == COMPENSATING;

            case EXECUTION_CLAIMED ->
                    newStatus == PRICE_VALIDATED ||
                    newStatus == COMPENSATING ||
                    newStatus == STALE_PRICE ||
                    newStatus == EXECUTION_FAILED;

            case PRICE_VALIDATED -> newStatus == EXECUTING || newStatus == COMPENSATING;

            case EXECUTING ->
                    newStatus == AWAITING_SETTLEMENT || newStatus == EXECUTION_FAILED || newStatus == COMPENSATING;

            case AWAITING_SETTLEMENT -> newStatus == COMPLETED || newStatus == COMPENSATING;

            case EXECUTION_FAILED, STALE_PRICE -> newStatus == COMPENSATING;

            case COMPENSATING -> newStatus == WAITING_COMPENSATION_CONFIRMATION || newStatus == COMPENSATED;

            case WAITING_COMPENSATION_CONFIRMATION -> newStatus == COMPENSATED;

            default -> false;
        };
    }
}
