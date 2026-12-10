package com.krasimirkolchev.tradingservice.messaging.dlq;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krasimirkolchev.apicommon.event.TradeEvent;
import com.krasimirkolchev.tradingservice.persistence.dlq.TradeDlqEvent;
import com.krasimirkolchev.tradingservice.persistence.dlq.TradeDlqRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class TradeDlqConsumer {
    private final TradeDlqRepository repository;
    private final ObjectMapper objectMapper;

    @Autowired
    public TradeDlqConsumer(TradeDlqRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(
            topics = "wallet.events.DLQ",
            groupId = "wallet-dlq-group",
            containerFactory = "tradeKafkaListenerFactory"
    )
    public void consume(TradeEvent event,
                        @Header(KafkaHeaders.RECEIVED_TOPIC) String topic,
                        @Header(KafkaHeaders.EXCEPTION_MESSAGE) String error) {

        try {
            String payload = objectMapper.writeValueAsString(event);

            TradeDlqEvent dlqEvent = new TradeDlqEvent(
                    event.getEventId(),
                    event.getSagaId(),
                    event.getTradeEventType(),
                    topic,
                    payload,
                    error
            );

            repository.saveAndFlush(dlqEvent);

            log.info("[TRADE DLQ] eventId={} sagaId={} type={} error={}",
                    event.getEventId(), event.getSagaId(), event.getTradeEventType(), error);

        } catch (Exception ex) {
            // LAST LINE OF DEFENSE
            log.error("CRITICAL: DLQ persistence failed with message {}", ex.getMessage(), ex);
        }
    }

}
