package com.krasimirkolchev.tradingservice.service;

import com.krasimirkolchev.tradingservice.dto.TradeOrderResponse;
import com.krasimirkolchev.tradingservice.dto.TradeRequest;
import com.krasimirkolchev.tradingservice.dto.TradeResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.data.domain.Page;

public interface TradeService {
    TradeResponse executeTrade(TradeRequest tradeRequest, String keycloakId);

    TradeResponse getTradeStatus(String sagaId, String keycloakId);

    Page<TradeOrderResponse> getTrades(String keycloakId, int page, int size);
}
