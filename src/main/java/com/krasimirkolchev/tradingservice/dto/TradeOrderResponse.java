package com.krasimirkolchev.tradingservice.dto;

import com.krasimirkolchev.tradingservice.enums.OrderStatus;
import com.krasimirkolchev.tradingservice.enums.SagaStatus;
import com.krasimirkolchev.tradingservice.enums.TradeSide;
import com.krasimirkolchev.tradingservice.enums.TradeType;
import com.krasimirkolchev.tradingservice.persistence.TradeSaga;

import java.math.BigDecimal;
import java.time.Instant;

public record TradeOrderResponse(
        String sagaId,
        String provider,
        String base,
        String quote,
        TradeSide side,
        TradeType type,
        Double amount,
        Double executedQty,
        Double quoteQty,
        Long exchangeOrderId,
        String clientOrderId,
        OrderStatus orderStatus,
        SagaStatus sagaStatus,
        String failureReason,
        Instant createdAt) {

    public static TradeOrderResponse from(TradeSaga tradeSaga) {
        return new TradeOrderResponse(
                tradeSaga.getSagaId(),
                tradeSaga.getProvider(),
                tradeSaga.getBaseCurrency(),
                tradeSaga.getQuoteCurrency(),
                tradeSaga.getTradeSide(),
                tradeSaga.getTradeType(),
                tradeSaga.getAmount() == null ? null : tradeSaga.getAmount().doubleValue(),
                tradeSaga.getExecutedQty() == null ? null : tradeSaga.getExecutedQty().doubleValue(),
                tradeSaga.getQuoteQty() == null ? null : tradeSaga.getQuoteQty().doubleValue(),
                tradeSaga.getExchangeOrderId(),
                tradeSaga.getClientOrderId(),
                tradeSaga.getOrderStatus(),
                tradeSaga.getSagaStatus(),
                tradeSaga.getFailureReason(),
                tradeSaga.getCreatedAt());
    }
}
