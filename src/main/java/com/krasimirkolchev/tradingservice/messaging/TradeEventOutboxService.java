package com.krasimirkolchev.tradingservice.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krasimirkolchev.apicommon.enums.TradeEventType;
import com.krasimirkolchev.apicommon.event.TradeEvent;
import com.krasimirkolchev.tradingservice.enums.TradeSide;
import com.krasimirkolchev.tradingservice.persistence.OutboxEvent;
import com.krasimirkolchev.tradingservice.persistence.OutboxEventRepository;
import com.krasimirkolchev.tradingservice.persistence.TradeSaga;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Slf4j
@Service
public class TradeEventOutboxService {
    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;

    @Autowired
    public TradeEventOutboxService(OutboxEventRepository outboxEventRepository, ObjectMapper objectMapper) {
        this.outboxEventRepository = outboxEventRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void save(TradeEvent event) {
        try {
            String payload = objectMapper.writeValueAsString(event);

            OutboxEvent outboxEvent = new OutboxEvent(
                    event.getSagaId(),
                    event.getTradeEventType().name(),
                    payload
            );

            outboxEventRepository.saveAndFlush(outboxEvent);

        } catch (Exception ex) {
            log.error("Unable to create trade outbox event for sagaId={}", event.getSagaId(), ex);
            throw new RuntimeException("Unable to create trade outbox event", ex);
        }
    }

    public void saveTradeRequested(TradeSaga saga) {
        TradeEvent event = buildEvent(saga, TradeEventType.TRADE_REQUESTED);
        event.setQuantity(saga.getAmount());
        save(event);
    }

    public void saveTradeExecuted(TradeSaga saga) {
        TradeEvent event = buildEvent(saga, TradeEventType.TRADE_EXECUTED);
        if (saga.getTradeSide() == TradeSide.BUY) {
            event.setQuantity(saga.getQuoteQty());        // USDC spent (fromCurrency)
            event.setReceivedQty(saga.getExecutedQty());  // BTC received (toCurrency)
        } else {
            event.setQuantity(saga.getExecutedQty());     // BTC spent (fromCurrency)
            event.setReceivedQty(saga.getQuoteQty());     // USDC received (toCurrency)
        }
        save(event);
    }

    public void saveTradeFailed(TradeSaga saga) {
        TradeEvent event = buildEvent(saga, TradeEventType.TRADE_FAILED);
        event.setQuantity(saga.getAmount());
        save(event);
    }

    private TradeEvent buildEvent(TradeSaga saga, TradeEventType type) {
        TradeEvent event = new TradeEvent();
        event.setEventId(UUID.randomUUID().toString());
        event.setSagaId(saga.getSagaId());
        event.setTradeEventType(type);
        event.setKeycloakId(saga.getKeycloakId());

        if (saga.getTradeSide() == TradeSide.BUY) {
            // BUY: spend quote currency, receive base currency
            event.setFromCurrency(saga.getQuoteCurrency());
            event.setToCurrency(saga.getBaseCurrency());
        } else {
            // SELL: spend base currency, receive quote currency
            event.setFromCurrency(saga.getBaseCurrency());
            event.setToCurrency(saga.getQuoteCurrency());
        }

        event.setCreatedAt(Instant.now());
        return event;
    }
}
