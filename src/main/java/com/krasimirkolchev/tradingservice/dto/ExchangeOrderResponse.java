package com.krasimirkolchev.tradingservice.dto;

import com.krasimirkolchev.tradingservice.enums.OrderStatus;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.math.BigDecimal;

@Data
@AllArgsConstructor
public class ExchangeOrderResponse {
    private Long exchangeOrderId;
    private String clientOrderId;
    private BigDecimal executedQty;
    private BigDecimal quoteQty;
    private OrderStatus status;
    public boolean isSuccess() {
        return status == OrderStatus.FILLED;
    }
}
