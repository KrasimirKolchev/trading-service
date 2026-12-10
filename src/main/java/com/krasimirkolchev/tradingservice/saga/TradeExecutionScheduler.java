package com.krasimirkolchev.tradingservice.saga;

import com.krasimirkolchev.tradingservice.enums.SagaStatus;
import com.krasimirkolchev.tradingservice.persistence.TradeSaga;
import com.krasimirkolchev.tradingservice.persistence.TradeSagaRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.List;

@Slf4j
@Service
public class TradeExecutionScheduler {
    private final TradeSagaRepository sagaRepository;
    private final SagaOrchestrator sagaOrchestrator;

    @Autowired
    public TradeExecutionScheduler(TradeSagaRepository sagaRepository, SagaOrchestrator sagaOrchestrator) {
        this.sagaRepository = sagaRepository;
        this.sagaOrchestrator = sagaOrchestrator;
    }

    @Scheduled(fixedDelayString = "${trade.execution.scheduler.fixed-delay}")
    public void executePendingTrades() {
        List<TradeSaga> sagas = sagaRepository.findForExecution(SagaStatus.FUNDS_RESERVED);

        for (TradeSaga saga : sagas) {
            try {
                if (sagaOrchestrator.claimExecution(saga.getSagaId())) {
                    sagaOrchestrator.executeTrade(saga.getSagaId());
                }
            } catch (Exception ex) {
                log.error("Trade execution failed saga:{}", saga.getSagaId(), ex);
            }
        }

    }
 }