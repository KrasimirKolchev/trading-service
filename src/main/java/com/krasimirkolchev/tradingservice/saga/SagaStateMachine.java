package com.krasimirkolchev.tradingservice.saga;

import com.krasimirkolchev.tradingservice.enums.SagaStatus;
import com.krasimirkolchev.tradingservice.persistence.TradeSaga;

public interface SagaStateMachine {
    void changeStatus(TradeSaga saga, SagaStatus newStatus);
}
