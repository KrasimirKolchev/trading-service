package com.krasimirkolchev.tradingservice.unitTests;

import com.binance.connector.client.common.ApiResponse;
import com.binance.connector.client.spot.rest.api.SpotRestApi;
import com.binance.connector.client.spot.rest.model.GetOrderResponse;
import com.binance.connector.client.spot.rest.model.NewOrderRequest;
import com.binance.connector.client.spot.rest.model.NewOrderResponse;
import com.krasimirkolchev.tradingservice.client.BinanceClient;
import com.krasimirkolchev.tradingservice.dto.ExchangeOrderResponse;
import com.krasimirkolchev.tradingservice.enums.OrderStatus;
import com.krasimirkolchev.tradingservice.exception.ExchangeCommunicationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

class BinanceClientTest {
    private static final String SAGA_ID = "123e4567-e89b-12d3-a456-426614174000";
    private SpotRestApi spotRestApi;
    private BinanceClient client;

    @BeforeEach
    void setUp() {
        spotRestApi = mock(SpotRestApi.class);
        client = new BinanceClient(spotRestApi);
    }

    @Test
    void placeMarketOrder_buy_usesQuoteOrderQtyAndMapsFilledOrder() {
        stubNewOrder("FILLED");

        ExchangeOrderResponse response = client.placeMarketOrder(
                "BTC", "USDC", "BUY", 21000.0, SAGA_ID);

        ArgumentCaptor<NewOrderRequest> captor = ArgumentCaptor.forClass(NewOrderRequest.class);
        verify(spotRestApi).newOrder(captor.capture());
        NewOrderRequest request = captor.getValue();
        assertThat(request.getSymbol()).isEqualTo("BTCUSDC");
        assertThat(request.getQuoteOrderQty()).isEqualTo(21000.0);
        assertThat(request.getQuantity()).isNull();
        assertThat(request.getNewClientOrderId()).isEqualTo(SAGA_ID);

        assertThat(response.getStatus()).isEqualTo(OrderStatus.FILLED);
        assertThat(response.getExchangeOrderId()).isEqualTo(123456L);
        assertThat(response.getExecutedQty()).isEqualByComparingTo(new BigDecimal("0.5"));
        assertThat(response.getQuoteQty()).isEqualByComparingTo(new BigDecimal("0.50000000"));
    }

    @Test
    void placeMarketOrder_sell_usesQuantity() {
        stubNewOrder("FILLED");

        client.placeMarketOrder("BTC", "USDC", "SELL", 0.5, SAGA_ID);

        ArgumentCaptor<NewOrderRequest> captor = ArgumentCaptor.forClass(NewOrderRequest.class);
        verify(spotRestApi).newOrder(captor.capture());
        assertThat(captor.getValue().getQuantity()).isEqualTo(0.5);
        assertThat(captor.getValue().getQuoteOrderQty()).isNull();
    }

    @Test
    void placeMarketOrder_sdkFailure_isWrappedAsUnknownOutcome() {
        when(spotRestApi.newOrder(any(NewOrderRequest.class))).thenThrow(new RuntimeException("Read timed out"));

        assertThatThrownBy(() -> client
                .placeMarketOrder("BTC", "USDC", "BUY", 21000.0, SAGA_ID))
                .isInstanceOf(ExchangeCommunicationException.class);
    }

    @Test
    void getOrder_mapsPartiallyFilledStatus() {
        stubGetOrder("PARTIALLY_FILLED");

        ExchangeOrderResponse response = client.getOrder("BTC", "USDC", null, SAGA_ID);

        assertThat(response.getStatus()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(response.getQuoteQty()).isEqualByComparingTo(new BigDecimal("0.26000000"));
        verify(spotRestApi).getOrder(eq("BTCUSDC"), isNull(), eq(SAGA_ID), any());
    }

    @Test
    void getOrder_orderDoesNotExist_returnsNull() {
        when(spotRestApi.getOrder(any(), any(), any(), any()))
                .thenThrow(new RuntimeException("{\"code\":-2013,\"msg\":\"Order does not exist.\"}"));

        assertThat(client.getOrder("BTC", "USDC", null, SAGA_ID)).isNull();
    }

    @Test
    void getOrder_otherFailure_isThrownNotTreatedAsNotFound() {
        when(spotRestApi.getOrder(any(), any(), any(), any()))
                .thenThrow(new RuntimeException("Connection refused"));

        assertThatThrownBy(() -> client.getOrder("BTC", "USDC", null, SAGA_ID))
                .isInstanceOf(ExchangeCommunicationException.class);
    }

    @SuppressWarnings("unchecked")
    private void stubNewOrder(String status) {
        NewOrderResponse order = mock(NewOrderResponse.class);
        when(order.getOrderId()).thenReturn(123456L);
        when(order.getClientOrderId()).thenReturn(SAGA_ID);
        when(order.getExecutedQty()).thenReturn("0.50000000");
        when(order.getCummulativeQuoteQty()).thenReturn("0.50000000");
        doReturn(status).when(order).getStatus();
        ApiResponse<NewOrderResponse> response = mock(ApiResponse.class);
        when(response.getData()).thenReturn(order);
        when(spotRestApi.newOrder(any(NewOrderRequest.class))).thenReturn(response);
    }

    @SuppressWarnings("unchecked")
    private void stubGetOrder(String status) {
        GetOrderResponse order = mock(GetOrderResponse.class);
        when(order.getOrderId()).thenReturn(123456L);
        when(order.getClientOrderId()).thenReturn(SAGA_ID);
        when(order.getExecutedQty()).thenReturn("0.25000000");
        when(order.getCummulativeQuoteQty()).thenReturn("0.26000000");
        doReturn(status).when(order).getStatus();
        ApiResponse<GetOrderResponse> response = mock(ApiResponse.class);
        when(response.getData()).thenReturn(order);
        when(spotRestApi.getOrder(eq("BTCUSDC"), any(), any(), any())).thenReturn(response);
    }
}