package com.krasimirkolchev.tradingservice.saga;

import com.krasimirkolchev.apicommon.event.TradeEvent;
import com.krasimirkolchev.tradingservice.dto.ExchangeOrderResponse;
import com.krasimirkolchev.tradingservice.persistence.TradeSaga;

public interface SagaOrchestrator {
    void handleWalletEvent(TradeEvent event);

    void executeTrade(String sagaId);

    boolean claimExecution(String sagaId);

    void saveExecutionResult(TradeSaga saga, ExchangeOrderResponse response);

    void completeSaga(TradeSaga saga);

    void markExecutionFailed(TradeSaga saga, String reason);
}
