package com.krasimirkolchev.tradingservice.unitTests;

import com.binance.connector.client.spot.rest.api.SpotRestApi;
import com.krasimirkolchev.apicommon.dto.ConversionRequest;
import com.krasimirkolchev.apicommon.dto.ConversionResponse;
import com.krasimirkolchev.apicommon.enums.RateStatus;
import com.krasimirkolchev.tradingservice.client.BinanceClient;
import com.krasimirkolchev.tradingservice.client.ExchangeClient;
import com.krasimirkolchev.tradingservice.client.ExchangeClientRegistry;
import com.krasimirkolchev.tradingservice.dto.ExchangeOrderResponse;
import com.krasimirkolchev.tradingservice.enums.SagaStatus;
import com.krasimirkolchev.tradingservice.enums.TradeSide;
import com.krasimirkolchev.tradingservice.messaging.TradeEventOutboxService;
import com.krasimirkolchev.tradingservice.persistence.TradeSaga;
import com.krasimirkolchev.tradingservice.saga.CompensationService;
import com.krasimirkolchev.tradingservice.saga.SagaStateMachine;
import com.krasimirkolchev.tradingservice.saga.TradeExecutionServiceImpl;
import com.krasimirkolchev.tradingservice.service.RatesServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

import static com.krasimirkolchev.tradingservice.common.TradeTestsCommon.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TradeExecutionServiceImplTest {
    @Mock
    private BinanceClient exchangeClient;
    @Mock
    private SpotRestApi spotRestApi;
    @Mock
    private RatesServiceImpl ratesService;
    @Mock
    private SagaStateMachine sagaStateMachine;
    @Mock
    private CompensationService compensationService;
    @Mock
    private TradeEventOutboxService outboxService;
    @Mock
    private ExchangeClientRegistry exchangeClientRegistry;
    private TradeExecutionServiceImpl tradeExecutionService;
    private static final BigDecimal MARKET_RATE = new BigDecimal("42000.00000000");
    private static final int RATE_SCALE = 8;

    @BeforeEach
    void setUp() {
        tradeExecutionService = new TradeExecutionServiceImpl(
                exchangeClientRegistry,
                ratesService,
                sagaStateMachine,
                outboxService,
                compensationService
        );
    }

    @Test
    void executeTrade_stalePrice_setsFailureReasonTransitionsAndThrows() {
        TradeSaga saga = createSaga(TradeSide.BUY);
        when(ratesService.convert(any(ConversionRequest.class), anyString()))
                .thenReturn(quoteToBaseResponse(BigDecimal.TEN, RateStatus.STALE));

        tradeExecutionService.executeTrade(saga);

        assertThat(saga.getFailureReason()).isNotBlank();
        verify(sagaStateMachine).changeStatus(saga, SagaStatus.STALE_PRICE);
        verifyNoInteractions(exchangeClient);
        verifyNoInteractions(outboxService);
    }

    @Test
    void executeTrade_nullConversionResponse_transitionsToStalePriceAndThrows() {
        TradeSaga saga = createSaga(TradeSide.BUY);
        when(ratesService.convert(any(ConversionRequest.class), anyString())).thenReturn(null);

        tradeExecutionService.executeTrade(saga);

        verify(sagaStateMachine).changeStatus(saga, SagaStatus.STALE_PRICE);
        verifyNoInteractions(exchangeClient);
    }

     @Test
     void executeTrade_sellSide_convertsBaseCurrencyToQuoteCurrency() {
         TradeSaga saga = createSaga(TradeSide.SELL);
         when(exchangeClientRegistry.get("binance")).thenReturn(exchangeClient);
         when(ratesService.convert(any(ConversionRequest.class), anyString()))
                 .thenReturn(baseToQuoteResponse(saga.getAmount(), RateStatus.FRESH));
         ExchangeOrderResponse orderResponse = successfulOrderResponse();
         when(exchangeClient.placeMarketOrder(anyString(), anyString(), anyString(), anyDouble(), anyString()))
                 .thenReturn(orderResponse);

         tradeExecutionService.executeTrade(saga);

         ArgumentCaptor<ConversionRequest> captor = ArgumentCaptor.forClass(ConversionRequest.class);
         verify(ratesService).convert(captor.capture(), eq(saga.getProvider()));
         assertThat(captor.getValue().fromCurrency()).isEqualTo(BASE_CURRENCY);
         assertThat(captor.getValue().toCurrency()).isEqualTo(QUOTE_CURRENCY);
     }

     @Test
     void executeTrade_sellSide_placesOrderTransitionsThroughStatesAndPublishes() {
         TradeSaga saga = createSaga(TradeSide.SELL);
         when(exchangeClientRegistry.get("binance")).thenReturn(exchangeClient);
         when(ratesService.convert(any(ConversionRequest.class), anyString()))
                 .thenReturn(baseToQuoteResponse(saga.getAmount(), RateStatus.FRESH));
         ExchangeOrderResponse orderResponse = successfulOrderResponse();
         when(exchangeClient.placeMarketOrder(
                 eq("BTC"),
                 eq("USDT"),
                 eq("SELL"),
                 eq(0.5d),
                 eq(SAGA_ID)))
                 .thenReturn(orderResponse);

         tradeExecutionService.executeTrade(saga);

         verify(sagaStateMachine).changeStatus(saga, SagaStatus.PRICE_VALIDATED);
         verify(sagaStateMachine).changeStatus(saga, SagaStatus.EXECUTING);
         verify(sagaStateMachine).changeStatus(saga, SagaStatus.AWAITING_SETTLEMENT);
         verify(outboxService).saveTradeExecuted(saga);

         assertThat(saga.getExecutedQty()).isEqualByComparingTo(new BigDecimal("0.50000000"));
         assertThat(saga.getQuoteQty()).isEqualByComparingTo(new BigDecimal("21000.00000000"));
     }

    @Test
    void executeTrade_buySide_convertsQuoteCurrencyToBaseCurrency() {
        TradeSaga saga = createSaga(TradeSide.BUY);
        when(ratesService.convert(any(ConversionRequest.class), anyString()))
                .thenReturn(quoteToBaseResponse(BigDecimal.valueOf(21000), RateStatus.FRESH));
        when(exchangeClientRegistry.get("binance")).thenReturn(exchangeClient);
        ExchangeOrderResponse orderResponse = successfulOrderResponse();
        when(exchangeClient.placeMarketOrder(anyString(), anyString(), anyString(), anyDouble(), anyString()))
                .thenReturn(orderResponse);

        tradeExecutionService.executeTrade(saga);

        ArgumentCaptor<ConversionRequest> captor = ArgumentCaptor.forClass(ConversionRequest.class);
        verify(ratesService).convert(captor.capture(), eq(saga.getProvider()));
        assertThat(captor.getValue().fromCurrency()).isEqualTo(QUOTE_CURRENCY);
        assertThat(captor.getValue().toCurrency()).isEqualTo(BASE_CURRENCY);
    }

    @Test
    void executeTrade_buySide_placesOrderTransitionsThroughStatesAndPublishes() {
        TradeSaga saga = createSaga(TradeSide.BUY);
        when(ratesService.convert(any(ConversionRequest.class), anyString()))
                .thenReturn(quoteToBaseResponse(BigDecimal.valueOf(21000), RateStatus.FRESH));
        when(exchangeClientRegistry.get("binance")).thenReturn(exchangeClient);

        ExchangeOrderResponse orderResponse = successfulOrderResponse();
        when(exchangeClient.placeMarketOrder(
                eq("BTC"),
                eq("USDT"),
                eq("BUY"),
                eq(0.5d),
                eq(SAGA_ID)))
                .thenReturn(orderResponse);

        tradeExecutionService.executeTrade(saga);

        verify(sagaStateMachine).changeStatus(saga, SagaStatus.PRICE_VALIDATED);
        verify(sagaStateMachine).changeStatus(saga, SagaStatus.EXECUTING);
        verify(sagaStateMachine).changeStatus(saga, SagaStatus.AWAITING_SETTLEMENT);
        verify(outboxService).saveTradeExecuted(saga);

        assertThat(saga.getExchangeOrderId()).isEqualTo(EXCHANGE_ORDER_ID);
        assertThat(saga.getClientOrderId()).isEqualTo(CLIENT_ORDER_ID);
        assertThat(saga.getExecutedQty()).isEqualByComparingTo(BigDecimal.valueOf(0.5));
        assertThat(saga.getQuoteQty()).isEqualByComparingTo(BigDecimal.valueOf(21000));
        assertThat(saga.getExecutionStartedAt()).isNotNull();
    }

    private ConversionResponse baseToQuoteResponse(BigDecimal inputAmount, RateStatus status) {
        BigDecimal outputAmount = inputAmount.multiply(MARKET_RATE).setScale(RATE_SCALE, RoundingMode.HALF_UP);
        return new ConversionResponse(
                BASE_CURRENCY,
                QUOTE_CURRENCY,
                inputAmount,
                MARKET_RATE,
                outputAmount,
                status,
                Instant.now(),
                "BINANCE");
    }

    private ConversionResponse quoteToBaseResponse(BigDecimal inputAmount, RateStatus status) {
        BigDecimal inverseRate = BigDecimal.ONE.divide(MARKET_RATE, RATE_SCALE, RoundingMode.HALF_UP);
        BigDecimal outputAmount = inputAmount.multiply(inverseRate).setScale(RATE_SCALE, RoundingMode.HALF_UP);
        return new ConversionResponse(
                QUOTE_CURRENCY,
                BASE_CURRENCY,
                inputAmount,
                inverseRate,
                outputAmount,
                status,
                Instant.now(),
                "BINANCE");
    }
}