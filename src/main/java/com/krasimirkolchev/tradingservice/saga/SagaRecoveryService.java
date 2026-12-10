package com.krasimirkolchev.tradingservice.saga;

import com.krasimirkolchev.tradingservice.persistence.TradeSaga;
import com.krasimirkolchev.tradingservice.persistence.TradeSagaRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

import static com.krasimirkolchev.tradingservice.enums.SagaStatus.*;

@Slf4j
@Service
public class SagaRecoveryService {
    private final TradeSagaRepository sagaRepository;
    private final SagaRecoveryProcessor recoveryProcessor;

    @Autowired
    public SagaRecoveryService(
            TradeSagaRepository sagaRepository,
            SagaRecoveryProcessor recoveryProcessor) {
        this.sagaRepository = sagaRepository;
        this.recoveryProcessor = recoveryProcessor;
    }

    @Transactional
    @Scheduled(fixedDelayString = "${saga.recovery.fixed-delay}")
    public void recoverStuckSagas() {
        Instant threshold = Instant.now().minusSeconds(60);

        List<TradeSaga> sagas =
                sagaRepository.findTop100BySagaStatusInAndUpdatedAtBefore(
                        List.of(
                                FUNDS_RESERVED,
                                EXECUTION_CLAIMED,
                                PRICE_VALIDATED,
                                EXECUTING,
                                AWAITING_SETTLEMENT,
                                COMPENSATING,
                                WAITING_COMPENSATION_CONFIRMATION
                        ),
                        threshold);

        for (TradeSaga saga : sagas) {
            try {
                recoveryProcessor.recoverSaga(saga.getSagaId());
                log.info("Recovering saga:{}", saga.getSagaId());
            } catch (Exception ex) {
                log.error("Recovery failed for saga:{}", saga.getSagaId(), ex);
            }
        }
    }
}