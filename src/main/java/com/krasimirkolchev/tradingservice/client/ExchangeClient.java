package com.krasimirkolchev.tradingservice.client;

import com.krasimirkolchev.tradingservice.dto.ExchangeOrderResponse;

public interface ExchangeClient {
    String getProvider();

    ExchangeOrderResponse placeMarketOrder(
            String baseCurrency, String quoteCurrency, String side, Double quantity, String sagaId);

    ExchangeOrderResponse getOrder(
            String baseCurrency, String quoteCurrency, Long orderId, String clientOrderId);
}
