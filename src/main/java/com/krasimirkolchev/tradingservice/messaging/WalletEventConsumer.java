package com.krasimirkolchev.tradingservice.messaging;

import com.krasimirkolchev.apicommon.event.TradeEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class WalletEventConsumer {
    private final WalletEventProcessor eventProcessor;

    @Autowired
    public WalletEventConsumer(WalletEventProcessor eventProcessor) {
        this.eventProcessor = eventProcessor;
    }

    @KafkaListener(
            topics = "${spring.kafka.topics.wallet-events}",
            groupId = "${trade.wallet-events.consumer-group}",
            containerFactory = "tradeKafkaListenerFactory")
    public void consume(TradeEvent event, Acknowledgment acknowledgment) {

        if (!eventProcessor.process(event)) {
            log.warn("Ignoring duplicate eventId: {}", event.getEventId());
        }
        acknowledgment.acknowledge();
    }
}
