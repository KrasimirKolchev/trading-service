package com.krasimirkolchev.tradingservice.saga;

import com.krasimirkolchev.tradingservice.exception.TradeSagaNotFoundException;
import com.krasimirkolchev.tradingservice.messaging.TradeEventOutboxService;
import com.krasimirkolchev.tradingservice.persistence.TradeSaga;
import com.krasimirkolchev.tradingservice.persistence.TradeSagaRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

import static com.krasimirkolchev.tradingservice.enums.SagaStatus.*;

@Slf4j
@Service
public class CompensationServiceImpl implements CompensationService {
    private final SagaStateMachine sagaStateMachine;
    private final TradeEventOutboxService outboxService;
    private final TradeSagaRepository sagaRepository;

    @Autowired
    public CompensationServiceImpl(SagaStateMachine sagaStateMachine,
                                   TradeEventOutboxService outboxService,
                                   TradeSagaRepository sagaRepository) {
        this.sagaStateMachine = sagaStateMachine;
        this.outboxService = outboxService;
        this.sagaRepository = sagaRepository;
    }

    @Override
    @Transactional
    public void compensate(TradeSaga saga) {
        TradeSaga forCompensation = sagaRepository.findByIdForUpdate(saga.getSagaId())
                .orElseThrow(() -> new TradeSagaNotFoundException(
                String.format("Saga with sagaId:%s not found during compensation", saga.getSagaId())));

        if (forCompensation.getSagaStatus() == WAITING_COMPENSATION_CONFIRMATION
                || forCompensation.getSagaStatus() == COMPENSATED) {
            log.info("Saga already compensated or awaiting confirmation:{}",
                    forCompensation.getSagaId());
            return;
        }
        log.info("Starting compensating saga:{}", forCompensation.getSagaId());
        sagaStateMachine.changeStatus(forCompensation, COMPENSATING);
        outboxService.saveTradeFailed(forCompensation);
        forCompensation.setLastCompensationAttempt(Instant.now());
        sagaStateMachine.changeStatus(forCompensation, WAITING_COMPENSATION_CONFIRMATION);
    }
}
