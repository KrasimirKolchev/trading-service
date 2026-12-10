package com.krasimirkolchev.tradingservice.saga;

import com.krasimirkolchev.apicommon.event.TradeEvent;
import com.krasimirkolchev.tradingservice.dto.ExchangeOrderResponse;
import com.krasimirkolchev.tradingservice.exception.TradeSagaNotFoundException;
import com.krasimirkolchev.tradingservice.messaging.TradeEventOutboxService;
import com.krasimirkolchev.tradingservice.persistence.TradeSaga;
import com.krasimirkolchev.tradingservice.persistence.TradeSagaRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.krasimirkolchev.tradingservice.enums.SagaStatus.*;

@Slf4j
@Service
public class SagaOrchestratorImpl implements SagaOrchestrator {
    private final TradeSagaRepository sagaRepository;
    private final TradeEventOutboxService outboxService;
    private final SagaStateMachine sagaStateMachine;
    private final TradeExecutionService tradeExecutionService;
    private final CompensationService compensationService;

    @Autowired
    public SagaOrchestratorImpl(
            TradeSagaRepository sagaRepository,
            TradeEventOutboxService outboxService,
            SagaStateMachine sagaStateMachine,
            TradeExecutionService tradeExecutionService,
            CompensationService compensationService) {
        this.sagaRepository = sagaRepository;
        this.tradeExecutionService = tradeExecutionService;
        this.outboxService = outboxService;
        this.sagaStateMachine = sagaStateMachine;
        this.compensationService = compensationService;
    }

    @Override
    @Transactional
    public void handleWalletEvent(TradeEvent event) {

        switch (event.getTradeEventType()) {

            case FUNDS_RESERVED -> handleFundsReserved(event);

            case FUNDS_RESERVATION_FAILED -> handleFundsReservationFailed(event);

            case FUNDS_CONFIRMED -> handleFundsConfirmed(event);

            case FUNDS_RELEASED -> handleFundsReleased(event);

            default -> throw new IllegalArgumentException(
                    "Unsupported wallet event type: " + event.getTradeEventType());
        }

    }

    @Override
    @Transactional
    public void executeTrade(String sagaId) {
        TradeSaga saga = sagaRepository.findById(sagaId)
                .orElseThrow(() ->
                        new TradeSagaNotFoundException(String.format("Saga with saga:%s not found", sagaId)));
        try {
            tradeExecutionService.executeTrade(saga);
            log.info("Trade execution finished saga:{}", saga.getSagaId());
        } catch (Exception ex) {
            log.error("Trade execution failed saga:{}", saga.getSagaId(), ex);
            markExecutionFailed(saga, ex.getMessage());
        }

    }

    @Override
    @Transactional
    public boolean claimExecution(String sagaId) {
        int updated = sagaRepository.claimExecution(sagaId, FUNDS_RESERVED, EXECUTION_CLAIMED);

        return updated == 1;
    }

    @Override
    @Transactional
    public void saveExecutionResult(TradeSaga saga, ExchangeOrderResponse response) {
        saga.setExecutedQty(response.getExecutedQty());
        saga.setQuoteQty(response.getQuoteQty());
        sagaStateMachine.changeStatus(saga, AWAITING_SETTLEMENT);

        outboxService.saveTradeExecuted(saga);
    }

    @Override
    @Transactional
    public void completeSaga(TradeSaga saga) {
        sagaStateMachine.changeStatus(saga, COMPLETED);
    }

    @Override
    @Transactional
    public void markExecutionFailed(TradeSaga saga, String reason) {
        saga.setFailureReason(reason);
        sagaStateMachine.changeStatus(saga, EXECUTION_FAILED);
        compensationService.compensate(saga);
    }

    private TradeSaga getSaga(TradeEvent event) {
        return sagaRepository.findById(event.getSagaId())
                .orElseThrow(() -> new TradeSagaNotFoundException("Saga with ID: " + event.getSagaId() + " not found"));
    }

    private void handleFundsReserved(TradeEvent event) {
        log.info("Handle funds reserved");
        TradeSaga saga = getSaga(event);
        sagaStateMachine.changeStatus(saga, FUNDS_RESERVED);
    }

    private void handleFundsReservationFailed(TradeEvent event) {
        log.info("Handle reservation failed");
        TradeSaga saga = getSaga(event);
        saga.setFailureReason(event.getReason());
        sagaStateMachine.changeStatus(saga, RESERVATION_FAILED);

        log.info("Trade reservation failed: sagaId:{}, reason:{}",
                saga.getSagaId(),
                event.getReason()
        );
    }

    private void handleFundsConfirmed(TradeEvent event) {
        log.info("Handle funds confirmed");
        TradeSaga saga = getSaga(event);
        sagaStateMachine.changeStatus(saga, COMPLETED);

        log.info("Trade completed: sagaId:{}", saga.getSagaId());
    }

    private void handleFundsReleased(TradeEvent event) {
        log.info("Funds released for saga:{}", event.getSagaId());
        TradeSaga saga = getSaga(event);

        if (saga.getSagaStatus() == COMPENSATED) {
            log.info("Saga already compensated. Ignoring duplicate confirmation:{}", saga.getSagaId());
            return;
        }

        sagaStateMachine.changeStatus(saga, COMPENSATED);

        log.info("Trade compensated: sagaId:{}", saga.getSagaId());
    }
}
