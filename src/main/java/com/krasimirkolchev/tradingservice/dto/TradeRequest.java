package com.krasimirkolchev.tradingservice.dto;


import com.krasimirkolchev.tradingservice.enums.TradeSide;
import com.krasimirkolchev.tradingservice.enums.TradeType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record TradeRequest(
        @NotBlank(message = "Base currency is required")
        String base,
        @NotBlank(message = "Quote currency is required")
        String quote,
        @NotNull(message = "Quantity is required")
        @DecimalMin(value = "0.0", inclusive = false, message = "Quantity must be greater than zero")
        BigDecimal quantity,
        @NotNull(message = "Trade side is required")
        TradeSide tradeSide,
        @NotNull(message = "Trade type is required")
        TradeType tradeType,
        @NotBlank(message = "Provider is required")
        String provider
) {
}
