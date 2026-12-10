package com.krasimirkolchev.tradingservice.messaging;

import com.krasimirkolchev.apicommon.event.TradeEvent;
import com.krasimirkolchev.tradingservice.saga.SagaOrchestrator;
import com.krasimirkolchev.tradingservice.service.InboxService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WalletEventProcessor {
    private final InboxService inboxService;
    private final SagaOrchestrator sagaOrchestrator;

    @Autowired
    public WalletEventProcessor(InboxService inboxService, SagaOrchestrator sagaOrchestrator) {
        this.inboxService = inboxService;
        this.sagaOrchestrator = sagaOrchestrator;
    }

    @Transactional
    public boolean process(TradeEvent event) {
        if (!inboxService.register(event.getEventId())) {
            return false;
        }
        sagaOrchestrator.handleWalletEvent(event);
        return true;
    }
}
