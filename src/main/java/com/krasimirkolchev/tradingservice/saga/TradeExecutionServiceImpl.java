package com.krasimirkolchev.tradingservice.saga;

import com.krasimirkolchev.apicommon.dto.ConversionRequest;
import com.krasimirkolchev.apicommon.dto.ConversionResponse;
import com.krasimirkolchev.apicommon.enums.RateStatus;
import com.krasimirkolchev.tradingservice.client.ExchangeClient;
import com.krasimirkolchev.tradingservice.client.ExchangeClientRegistry;
import com.krasimirkolchev.tradingservice.dto.ExchangeOrderResponse;
import com.krasimirkolchev.tradingservice.enums.TradeSide;
import com.krasimirkolchev.tradingservice.exception.UnsupportedExchangeException;
import com.krasimirkolchev.tradingservice.messaging.TradeEventOutboxService;
import com.krasimirkolchev.tradingservice.persistence.TradeSaga;
import com.krasimirkolchev.tradingservice.service.RatesServiceImpl;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

import static com.krasimirkolchev.tradingservice.enums.SagaStatus.*;
import static com.krasimirkolchev.tradingservice.enums.SagaStatus.AWAITING_SETTLEMENT;

@Slf4j
@Service
public class TradeExecutionServiceImpl implements TradeExecutionService {
    private final ExchangeClientRegistry exchangeClientRegistry;
    private final RatesServiceImpl ratesService;
    private final SagaStateMachine sagaStateMachine;
    private final TradeEventOutboxService outboxService;
    private final CompensationService compensationService;

    @Autowired
    public TradeExecutionServiceImpl(
            ExchangeClientRegistry exchangeClientRegistry,
            RatesServiceImpl ratesService,
            SagaStateMachine sagaStateMachine,
            TradeEventOutboxService outboxService,
            CompensationService compensationService) {
        this.exchangeClientRegistry = exchangeClientRegistry;
        this.ratesService = ratesService;
        this.sagaStateMachine = sagaStateMachine;
        this.outboxService = outboxService;
        this.compensationService = compensationService;
    }

    @Override
    @Transactional
    public void executeTrade(TradeSaga saga) {
        String provider = saga.getProvider();

        ExchangeClient exchangeClient;
        try {
            exchangeClient = exchangeClientRegistry.get(provider);
        } catch (UnsupportedExchangeException ex) {
            log.error("Unsupported exchange:{} for saga:{}", provider, saga.getSagaId());
            saga.setFailureReason("Unsupported exchange: " + provider);
            sagaStateMachine.changeStatus(saga, EXECUTION_FAILED);
            compensationService.compensate(saga);
            return;
        }

        ConversionRequest conversionRequest = saga.getTradeSide() == TradeSide.BUY
                ? new ConversionRequest(saga.getQuoteCurrency(), saga.getBaseCurrency(), saga.getAmount())
                : new ConversionRequest(saga.getBaseCurrency(), saga.getQuoteCurrency(), saga.getAmount());

        ConversionResponse conversionResponse = ratesService.convert(conversionRequest, provider);

        if (conversionResponse == null || conversionResponse.rateStatus() == RateStatus.STALE) {
            log.info("Exchange order failed for saga:{} with:{}", saga.getSagaId(), RateStatus.STALE);
            saga.setFailureReason("Price data is stale");
            sagaStateMachine.changeStatus(saga, STALE_PRICE);
            compensationService.compensate(saga);
            return;
        }

        sagaStateMachine.changeStatus(saga, PRICE_VALIDATED);
        saga.setExecutionStartedAt(Instant.now());
        sagaStateMachine.changeStatus(saga, EXECUTING);

        ExchangeOrderResponse response;
        try {
         response = exchangeClient.placeMarketOrder(
                    saga.getBaseCurrency(),
                    saga.getQuoteCurrency(),
                    saga.getTradeSide().name(),
                    saga.getAmount().doubleValue(),
                    saga.getSagaId()
            );
        } catch (RuntimeException ex) {
            log.warn("Order call failed for saga:{} on {}, reconciling", saga.getSagaId(), provider, ex);
            response = reconcile(exchangeClient, saga);
            if (response == null) {
                log.error("Order state unknown for saga:{} on {}; left in EXECUTING", saga.getSagaId(), provider);
                return;
            }
        }

        if (response != null) {
            saga.setExchangeOrderId(response.getExchangeOrderId());
            saga.setClientOrderId(response.getClientOrderId());
            saga.setExecutedQty(response.getExecutedQty());
            saga.setQuoteQty(response.getQuoteQty());
            saga.setOrderStatus(response.getStatus());
        }

        if (response == null || !response.isSuccess()) {
            String statusInfo = response != null ? String.valueOf(response.getStatus()) : "no response";
            log.info("Exchange order failed for saga:{} with:{}", saga.getSagaId(), statusInfo);
            saga.setFailureReason("Exchange order failed for saga: " + saga.getSagaId() + " with " + statusInfo);
            sagaStateMachine.changeStatus(saga, EXECUTION_FAILED);
            compensationService.compensate(saga);
            return;
        }

        sagaStateMachine.changeStatus(saga, AWAITING_SETTLEMENT);
        outboxService.saveTradeExecuted(saga);
        log.info("Trade execution awaiting settlement saga:{}", saga.getSagaId());
    }

    private ExchangeOrderResponse reconcile(ExchangeClient client, TradeSaga saga) {
        try {
            return client.getOrder(saga.getBaseCurrency(), saga.getQuoteCurrency(), null, saga.getSagaId());
        } catch (RuntimeException ex) {
            log.warn("Reconciliation lookup failed for saga:{}", saga.getSagaId(), ex);
            return null;
        }
    }
}
