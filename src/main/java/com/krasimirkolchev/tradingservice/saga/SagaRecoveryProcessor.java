package com.krasimirkolchev.tradingservice.saga;

import com.krasimirkolchev.tradingservice.client.ExchangeClient;
import com.krasimirkolchev.tradingservice.client.ExchangeClientRegistry;
import com.krasimirkolchev.tradingservice.dto.ExchangeOrderResponse;
import com.krasimirkolchev.tradingservice.enums.OrderStatus;
import com.krasimirkolchev.tradingservice.exception.TradeSagaNotFoundException;
import com.krasimirkolchev.tradingservice.messaging.TradeEventOutboxService;
import com.krasimirkolchev.tradingservice.persistence.TradeSaga;
import com.krasimirkolchev.tradingservice.persistence.TradeSagaRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;

@Slf4j
@Service
public class SagaRecoveryProcessor {
    private final SagaOrchestrator sagaOrchestrator;
    private final ExchangeClientRegistry exchangeClientRegistry;
    private final TradeSagaRepository sagaRepository;
    private final CompensationServiceImpl compensationService;
    private final TradeEventOutboxService outboxService;
    private final Duration compensationRetryTimeout;
    private final int maxCompensationAttempts;

    @Autowired
    public SagaRecoveryProcessor(
            SagaOrchestrator sagaOrchestrator,
            ExchangeClientRegistry exchangeClientRegistry,
            TradeSagaRepository sagaRepository,
            CompensationServiceImpl compensationService,
            TradeEventOutboxService outboxService,
            @Value("${saga.compensation.retry.timeout}")
            Duration compensationRetryTimeout,
            @Value("${saga.compensation.retry.max-attempts}")
            int maxCompensationAttempts) {
        this.sagaOrchestrator = sagaOrchestrator;
        this.exchangeClientRegistry = exchangeClientRegistry;
        this.sagaRepository = sagaRepository;
        this.compensationService = compensationService;
        this.outboxService = outboxService;
        this.compensationRetryTimeout = compensationRetryTimeout;
        this.maxCompensationAttempts = maxCompensationAttempts;
    }

    @Transactional
    public void recoverSaga(String sagaId) {
        TradeSaga saga = sagaRepository.findByIdForUpdate(sagaId)
                .orElseThrow(() ->
                        new TradeSagaNotFoundException(String
                                .format("Saga with sagaId: %s not found when recovering", sagaId)));

        log.warn("Recovering stuck saga:{} status:{}", saga.getSagaId(), saga.getSagaStatus());

        switch (saga.getSagaStatus()) {
            case EXECUTING -> recoverExecution(saga);

            case AWAITING_SETTLEMENT -> recoverSettlement(saga);

            case FUNDS_RESERVED,
                 EXECUTION_CLAIMED,
                 PRICE_VALIDATED -> compensationService.compensate(saga);

            case COMPENSATING,
                 WAITING_COMPENSATION_CONFIRMATION -> retryCompensation(saga);

            default -> log.warn("No recovery strategy for {}", saga.getSagaStatus());
        }
    }

    private void recoverExecution(TradeSaga saga) {
        ExchangeOrderResponse response = lookupOrder(saga);

        if (response == null) {
            log.warn("No exchange order found saga: {}", saga.getSagaId());
            compensationService.compensate(saga);
        } else if (response.isSuccess()) {
            saga.setExecutedQty(response.getExecutedQty());
            saga.setQuoteQty(response.getQuoteQty());
            sagaOrchestrator.saveExecutionResult(saga, response);
            log.info("Exchange order found:{}, saga:{}", response.getExchangeOrderId(), saga.getSagaId());
        } else if (response.getStatus() == OrderStatus.CANCELED || response.getStatus() == OrderStatus.REJECTED) {
            sagaOrchestrator.markExecutionFailed(saga, "Exchange order failed: " + response.getStatus());
            log.warn("Exchange order {}:{}, saga:{}",
                    response.getExchangeOrderId(), response.getStatus(), saga.getSagaId());
        } else {
            log.warn("Exchange order {}:{} for saga:{}; Leaving for next recovery cycle",
                    response.getExchangeOrderId(), response.getStatus(), saga.getSagaId());

        }
    }

    private void recoverSettlement(TradeSaga saga) {
        ExchangeOrderResponse response = lookupOrder(saga);

        if (response == null || !response.isSuccess()) {
            compensationService.compensate(saga);
        }
    }

    private ExchangeOrderResponse lookupOrder(TradeSaga saga) {
        ExchangeClient client = exchangeClientRegistry.get(saga.getProvider());
        // clientOrderId / exchangeOrderId are unset for sagas stuck in EXECUTING: fall back to sagaId
        String clientOrderId = saga.getClientOrderId() != null ? saga.getClientOrderId() : saga.getSagaId();
        return client.getOrder(
                saga.getBaseCurrency(),
                saga.getQuoteCurrency(),
                saga.getExchangeOrderId(),
                clientOrderId);
    }


    private void retryCompensation(TradeSaga saga) {
        Instant now = Instant.now();

        Instant lastAttempt = saga.getLastCompensationAttempt() != null
                ? saga.getLastCompensationAttempt()
                : saga.getUpdatedAt();

        Instant nextRetry = lastAttempt.plus(compensationRetryTimeout);

        if (now.isBefore(nextRetry)) {
            log.warn("Compensation retry not due yet. saga:{}, nextRetryAt:{}",
                    saga.getSagaId(),
                    nextRetry);
            return;
        }

        if (saga.getCompensationRetryCount() >= maxCompensationAttempts) {
            log.error("Maximum compensation retries exceeded. saga:{}, attempts:{}, status:{}. Manual intervention required.",
                    saga.getSagaId(), saga.getCompensationRetryCount(), saga.getSagaStatus());
            return;
        }

        log.warn("Retrying compensation. saga:{}, attempt: {}/{}",
                saga.getSagaId(), saga.getCompensationRetryCount() + 1, maxCompensationAttempts);

        outboxService.saveTradeFailed(saga);

        saga.setCompensationRetryCount(saga.getCompensationRetryCount() + 1);

        saga.setLastCompensationAttempt(now);
        saga.setUpdatedAt(now);

        sagaRepository.saveAndFlush(saga);

        log.info("Compensation retry scheduled. saga:{}, retryCount:{}, nextRetryAt:{}",
                saga.getSagaId(), saga.getCompensationRetryCount(), now.plus(compensationRetryTimeout)
        );
    }
}
