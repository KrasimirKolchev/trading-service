package com.krasimirkolchev.tradingservice.saga;

import com.krasimirkolchev.tradingservice.persistence.TradeSaga;

public interface CompensationService {
    void compensate(TradeSaga saga);
}
