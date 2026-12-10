package com.krasimirkolchev.tradingservice.saga;

import com.krasimirkolchev.tradingservice.persistence.TradeSaga;

public interface TradeExecutionService {
    void executeTrade(TradeSaga saga);
}
