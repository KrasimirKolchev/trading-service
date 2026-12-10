package com.krasimirkolchev.tradingservice.common;

import com.binance.connector.client.spot.rest.model.NewOrderResponse;
import com.krasimirkolchev.apicommon.enums.TradeEventType;
import com.krasimirkolchev.apicommon.event.TradeEvent;
import com.krasimirkolchev.tradingservice.dto.ExchangeOrderResponse;
import com.krasimirkolchev.tradingservice.dto.TradeRequest;
import com.krasimirkolchev.tradingservice.enums.OrderStatus;
import com.krasimirkolchev.tradingservice.enums.SagaStatus;
import com.krasimirkolchev.tradingservice.enums.TradeSide;
import com.krasimirkolchev.tradingservice.enums.TradeType;
import com.krasimirkolchev.tradingservice.persistence.OutboxEvent;
import com.krasimirkolchev.tradingservice.persistence.TradeSaga;

import java.math.BigDecimal;
import java.time.Instant;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class TradeTestsCommon {
    public static final String SAGA_ID = "saga-1";
    public static final String EVENT_ID = "evt-1";
    public static final String KEYCLOAK_ID = "keycloak-1";
    public static final String BASE_CURRENCY = "BTC";
    public static final String QUOTE_CURRENCY = "USDT";
    public static final String CLIENT_ORDER_ID = "client-order-1";
    public static final Long EXCHANGE_ORDER_ID = 123456L;

    public static TradeSaga createSaga(TradeSide side) {
        TradeSaga saga = new TradeSaga();
        saga.setSagaId(SAGA_ID);
        saga.setKeycloakId(KEYCLOAK_ID);
        saga.setBaseCurrency(BASE_CURRENCY);
        saga.setQuoteCurrency(QUOTE_CURRENCY);
        saga.setAmount(BigDecimal.valueOf(0.5));
        saga.setTradeSide(side);
        saga.setSagaStatus(SagaStatus.EXECUTION_CLAIMED);
        saga.setProvider("binance");
        return saga;
    }

    public static TradeSaga buildSaga(SagaStatus status, TradeSide side, String provider) {
        TradeSaga saga = new TradeSaga(
                KEYCLOAK_ID,
                BASE_CURRENCY,
                QUOTE_CURRENCY,
                side,
                TradeType.MARKET,
                new BigDecimal("0.50000000"),
                status,
                provider,
                OrderStatus.NEW,
                Instant.now(),
                Instant.now());
        saga.setExchangeOrderId(123456L);
        saga.setClientOrderId("client-order-1");
        return saga;
    }

    public static TradeSaga buildSaga(String id, String quote) {
        TradeSaga saga = buildSaga(SagaStatus.CREATED, TradeSide.BUY, "binance");
        saga.setSagaId(id);
        saga.setQuoteQty(new BigDecimal(quote));
        return saga;
    }

    public static TradeSaga createSaga(SagaStatus status) {
        TradeSaga saga = new TradeSaga();
        saga.setSagaId(SAGA_ID);
        saga.setKeycloakId(KEYCLOAK_ID);
        saga.setSagaStatus(status);
        saga.setUpdatedAt(Instant.now());
        return saga;
    }

    public static TradeEvent createTradeEvent(TradeEventType type) {
        TradeEvent event = new TradeEvent();
        event.setEventId(EVENT_ID);
        event.setSagaId(SAGA_ID);
        event.setTradeEventType(type);
        return event;
    }

    public static TradeRequest createTradeRequest() {
        return new TradeRequest(
                BASE_CURRENCY,
                QUOTE_CURRENCY,
                new BigDecimal("0.50000000"),
                TradeSide.BUY,
                TradeType.MARKET,
                "okx");
    }

    public static OutboxEvent buildOutboxEvent(String sagaId, TradeEventType type, String payload) {
        return new OutboxEvent(sagaId, type.name(), payload);
    }

    public static ExchangeOrderResponse successfulOrderResponse() {
        ExchangeOrderResponse response = mock(ExchangeOrderResponse.class);
        when(response.getExchangeOrderId()).thenReturn(EXCHANGE_ORDER_ID);
        when(response.getClientOrderId()).thenReturn(CLIENT_ORDER_ID);
        when(response.getExecutedQty()).thenReturn(new BigDecimal("0.50000000"));
        when(response.getQuoteQty()).thenReturn(new BigDecimal("21000.00000000"));
        when(response.isSuccess()).thenReturn(true);
        return response;
    }

    public static NewOrderResponse successfulResponse() {
        NewOrderResponse response = mock(NewOrderResponse.class);
        when(response.getOrderId()).thenReturn(EXCHANGE_ORDER_ID);
        when(response.getClientOrderId()).thenReturn(CLIENT_ORDER_ID);
        when(response.getExecutedQty()).thenReturn("0.50000000");
        when(response.getExecutedQty()).thenReturn("21000.00000000");
        when(response.getStatus()).thenReturn("FILLED");
        return response;
    }

    public static ExchangeOrderResponse failedOrderResponse() {
        ExchangeOrderResponse response = mock(ExchangeOrderResponse.class);
        when(response.isSuccess()).thenReturn(false);
        when(response.getStatus()).thenReturn(OrderStatus.CANCELED);
        return response;
    }
}
