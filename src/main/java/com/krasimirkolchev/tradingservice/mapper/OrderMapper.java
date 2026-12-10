package com.krasimirkolchev.tradingservice.mapper;

import com.binance.connector.client.spot.rest.model.NewOrderResponse;
import com.binance.connector.client.spot.rest.model.NewOrderResponseFillsInner;
import com.krasimirkolchev.tradingservice.enums.OrderStatus;
import com.krasimirkolchev.tradingservice.enums.TradeSide;
import com.krasimirkolchev.tradingservice.enums.TradeType;
import com.krasimirkolchev.tradingservice.persistence.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Component
public class OrderMapper {
    public Order toEntity(NewOrderResponse response, String keycloakId) {
        Order order = new Order();

        order.setKeycloakId(keycloakId);
        order.setSymbol(response.getSymbol());
        order.setOrderId(response.getOrderId());
        order.setOrderListId(response.getOrderListId());
        order.setClientOrderId(response.getClientOrderId());
        order.setTransactTime(response.getTransactTime());

        TradeType type = TradeType.valueOf(response.getType());
        order.setType(type);

        order.setSide(TradeSide.valueOf(response.getSide()));
        order.setStatus(OrderStatus.valueOf(response.getStatus()));

        order.setOrigQty(new BigDecimal(response.getOrigQty()));
        order.setExecutedQty(new BigDecimal(response.getExecutedQty()));
        order.setOrigQuoteOrderQty(new BigDecimal(response.getOrigQuoteOrderQty()));
        order.setCumulativeQuoteQty(new BigDecimal(response.getCummulativeQuoteQty()));

        if (type == TradeType.MARKET) {
            order.setPrice(extractAvgPriceFromFills(response));
        } else {
            order.setPrice(new BigDecimal(response.getPrice()));
        }

        order.setTimeInForce(response.getTimeInForce());
        order.setWorkingTime(response.getWorkingTime());
        order.setSelfTradePreventionMode(response.getSelfTradePreventionMode());

        return order;
    }

    private static BigDecimal extractAvgPriceFromFills(NewOrderResponse response) {
        if (response.getFills() == null || response.getFills().isEmpty()) {
            return BigDecimal.ZERO;
        }

        BigDecimal totalQty = BigDecimal.ZERO;
        BigDecimal totalCost = BigDecimal.ZERO;

        for (NewOrderResponseFillsInner fill : response.getFills()) {
            BigDecimal price = new BigDecimal(fill.getPrice());
            BigDecimal qty = new BigDecimal(fill.getQty());

            totalQty = totalQty.add(qty);
            totalCost = totalCost.add(price.multiply(qty));
        }

        return totalQty.compareTo(BigDecimal.ZERO) == 0
                ? BigDecimal.ZERO
                : totalCost.divide(totalQty, 8, RoundingMode.HALF_UP);
    }
}
