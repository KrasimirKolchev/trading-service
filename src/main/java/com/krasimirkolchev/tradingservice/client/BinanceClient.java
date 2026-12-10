package com.krasimirkolchev.tradingservice.client;

import com.binance.connector.client.common.ApiResponse;
import com.binance.connector.client.spot.rest.api.SpotRestApi;
import com.binance.connector.client.spot.rest.model.*;

import java.math.BigDecimal;
import java.io.*;
import java.util.*;

import com.krasimirkolchev.tradingservice.dto.ExchangeOrderResponse;
import com.krasimirkolchev.tradingservice.enums.OrderStatus;
import com.krasimirkolchev.tradingservice.exception.ExchangeCommunicationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class BinanceClient implements ExchangeClient {
    private static final String ORDER_NOT_FOUND_CODE = "-2013";
    private final SpotRestApi spotRestApi;

    @Autowired
    public BinanceClient(SpotRestApi spotRestApi) {
        this.spotRestApi = spotRestApi;
    }

    @Override
    public String getProvider() {
        return "BINANCE";
    }

    @Override
    public ExchangeOrderResponse placeMarketOrder(String baseCurrency,
                                                  String quoteCurrency,
                                                  String side,
                                                  Double quantity,
                                                  String sagaId) {
        NewOrderRequest newOrderRequest = new NewOrderRequest();
        newOrderRequest.symbol(formatSymbol(baseCurrency, quoteCurrency));
        newOrderRequest.side(Side.valueOf(side));
        newOrderRequest.type(OrderType.valueOf(OrderType.MARKET.getValue()));
        if ("BUY".equalsIgnoreCase(side)) {
            newOrderRequest.quoteOrderQty(quantity);
        } else {
            newOrderRequest.quantity(quantity);
        }
        newOrderRequest.setNewClientOrderId(sagaId);

        try {
            ApiResponse<NewOrderResponse> response = spotRestApi.newOrder(newOrderRequest);
            NewOrderResponse newOrderResponse = response.getData();
            return new ExchangeOrderResponse(
                    newOrderResponse.getOrderId(),
                    newOrderResponse.getClientOrderId(),
                    new BigDecimal(newOrderResponse.getExecutedQty()),
                    new BigDecimal(newOrderResponse.getCummulativeQuoteQty()),
                    mapStatus(newOrderResponse.getStatus()));
        } catch (RuntimeException ex) {
            throw new ExchangeCommunicationException("Binance newOrder failed: " + ex.getMessage(), ex);
        }
    }

    @Override
    public ExchangeOrderResponse getOrder(String baseCurrency,
                                          String quoteCurrency,
                                          Long orderId,
                                          String clientOrderId) {
        try {
            ApiResponse<GetOrderResponse> response = spotRestApi.getOrder(
                    formatSymbol(baseCurrency, quoteCurrency),
                    orderId, clientOrderId,
                    null);
            GetOrderResponse order = response.getData();

            if (order == null) {
                return null;
            }

            return new ExchangeOrderResponse(
                    order.getOrderId(),
                    order.getClientOrderId(),
                    new BigDecimal(order.getExecutedQty()),
                    new BigDecimal(order.getCummulativeQuoteQty()),
                    mapStatus(order.getStatus()));
        } catch (RuntimeException ex) {
            if (isOrderNotFound(ex)) {
                return null;
            }
            throw new ExchangeCommunicationException("Binance getOrder failed: " + ex.getMessage(), ex);
        }
    }

    /** Binance error -2013 "Order does not exist". Refine to the SDK's ApiException#getCode() if available. */
    private boolean isOrderNotFound(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            String msg = t.getMessage();
            if (msg != null && msg.contains(ORDER_NOT_FOUND_CODE)) {
                return true;
            }
        }
        return false;
    }

    private String formatSymbol(String baseCurrency, String quoteCurrency) {
        return baseCurrency + quoteCurrency;
    }

    private OrderStatus mapStatus(Object binanceStatus) {
        // adjust the switch to whatever enum/string type the SDK's response.getStatus() returns
        String status = binanceStatus.toString();
        return switch (status) {
            case "FILLED" -> OrderStatus.FILLED;
            case "PARTIALLY_FILLED" -> OrderStatus.PARTIALLY_FILLED;
            case "CANCELED" -> OrderStatus.CANCELED;
            case "REJECTED" -> OrderStatus.REJECTED;
            default -> OrderStatus.NEW;
        };
    }
}
