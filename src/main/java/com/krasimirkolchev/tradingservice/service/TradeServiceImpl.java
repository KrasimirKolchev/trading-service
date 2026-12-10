package com.krasimirkolchev.tradingservice.service;

import com.krasimirkolchev.tradingservice.dto.TradeOrderResponse;
import com.krasimirkolchev.tradingservice.dto.TradeRequest;
import com.krasimirkolchev.tradingservice.dto.TradeResponse;
import com.krasimirkolchev.tradingservice.enums.OrderStatus;
import com.krasimirkolchev.tradingservice.enums.SagaStatus;
import com.krasimirkolchev.tradingservice.exception.TradeSagaNotFoundException;
import com.krasimirkolchev.tradingservice.messaging.TradeEventOutboxService;
import com.krasimirkolchev.tradingservice.persistence.TradeSaga;
import com.krasimirkolchev.tradingservice.persistence.TradeSagaRepository;
import org.hibernate.query.SortDirection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.data.web.SpringDataWebProperties;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class TradeServiceImpl implements TradeService {
    private final TradeSagaRepository sagaRepository;
    private final TradeEventOutboxService outboxService;

    @Autowired
    public TradeServiceImpl(
            TradeSagaRepository sagaRepository,
            TradeEventOutboxService outboxService) {
        this.sagaRepository = sagaRepository;
        this.outboxService = outboxService;
    }

    @Override
    @Transactional
    public TradeResponse executeTrade(TradeRequest tradeRequest, String keycloakId) {
        TradeSaga saga = new TradeSaga(
                keycloakId,
                tradeRequest.base(),
                tradeRequest.quote(),
                tradeRequest.tradeSide(),
                tradeRequest.tradeType(),
                tradeRequest.quantity(),
                SagaStatus.CREATED,
                tradeRequest.provider(),
                OrderStatus.NEW,
                Instant.now(),
                Instant.now());

        TradeSaga entity = sagaRepository.saveAndFlush(saga);

        outboxService.saveTradeRequested(entity);

        return new TradeResponse(
                entity.getSagaId(),
                entity.getSagaStatus().name()
        );
    }

    @Override
    public TradeResponse getTradeStatus(String sagaId, String keycloakId) {
        TradeSaga saga = sagaRepository.findById(sagaId)
                .filter(s -> s.getKeycloakId().equals(keycloakId))
                .orElseThrow(() -> new TradeSagaNotFoundException("Saga with Id:" + sagaId + " not found"));

        return new TradeResponse(
                saga.getSagaId(),
                saga.getSagaStatus().name()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public Page<TradeOrderResponse> getTrades(String keycloakId, int page, int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        return sagaRepository.findAllByKeycloakId(keycloakId, pageable).map(TradeOrderResponse::from);
    }

}
