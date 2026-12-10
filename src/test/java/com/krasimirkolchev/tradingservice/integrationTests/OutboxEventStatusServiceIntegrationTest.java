package com.krasimirkolchev.tradingservice.integrationTests;

import com.krasimirkolchev.tradingservice.messaging.OutboxEventStatusService;
import com.krasimirkolchev.tradingservice.persistence.OutboxEvent;
import com.krasimirkolchev.tradingservice.persistence.OutboxEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static com.krasimirkolchev.apicommon.enums.TradeEventType.TRADE_REQUESTED;
import static com.krasimirkolchev.tradingservice.common.TradeTestsCommon.buildOutboxEvent;
import static org.assertj.core.api.Assertions.assertThat;

@TestPropertySource(properties = {"outbox.publisher.max-attempts=3"})
class OutboxEventStatusServiceIntegrationTest extends BaseIntegrationTest {
    @Autowired
    private OutboxEventStatusService statusService;

    @Test
    @Transactional
    void shouldIncrementRetryCountAndMakeEventAvailableAgain() {
        OutboxEvent event = buildOutboxEvent(
                UUID.randomUUID().toString(),
                TRADE_REQUESTED,
                """
                        {"eventId": "event-1", "sagaId": "saga-1"}
                        """);
        event.setProcessing(true);

        OutboxEvent saved = outboxEventRepository.saveAndFlush(event);

        statusService.resetProcessing(saved);

        OutboxEvent current = outboxEventRepository.findById(saved.getId())
                .orElseThrow();

        assertThat(current.isProcessing()).isFalse();
        assertThat(current.getRetryCount()).isEqualTo(1);
        assertThat(current.isFailed()).isFalse();

        assertThat(outboxEventRepository
                .findTop100ByPublishedFalseAndFailedFalseAndProcessingFalseOrderByCreatedAtAsc())
                .extracting(OutboxEvent::getId)
                .contains(saved.getId());
    }

    @Test
    @Transactional
    void shouldMarkEventAsFailedAfterMaximumAttempts() {
        OutboxEvent event = buildOutboxEvent(
                UUID.randomUUID().toString(),
                TRADE_REQUESTED,
                """
                        {"eventId": "event-1", "sagaId": "saga-1"}
                        """);
        event.setProcessing(true);
        event.setRetryCount(2);

        OutboxEvent saved = outboxEventRepository.saveAndFlush(event);

        statusService.resetProcessing(saved);

        OutboxEvent current = outboxEventRepository.findById(saved.getId())
                .orElseThrow();

        assertThat(current.getRetryCount()).isEqualTo(3);
        assertThat(current.isProcessing()).isFalse();
        assertThat(current.isFailed()).isTrue();
        assertThat(current.getFailureReason()).contains("Maximum trading outbox publishing attempts exceeded");

        assertThat(outboxEventRepository
                .findTop100ByPublishedFalseAndFailedFalseAndProcessingFalseOrderByCreatedAtAsc())
                .extracting(OutboxEvent::getId)
                .doesNotContain(saved.getId());
    }

    @Test
    void shouldMarkEventAsPublished() {
        OutboxEvent event = buildOutboxEvent(
                UUID.randomUUID().toString(),
                TRADE_REQUESTED,
                """
                        {"eventId": "event-1", "sagaId": "saga-1"}
                        """);

        event.setProcessing(true);

        OutboxEvent saved = outboxEventRepository.saveAndFlush(event);

        statusService.markPublished(saved);

        OutboxEvent current = outboxEventRepository.findById(saved.getId())
                .orElseThrow();

        assertThat(current.isPublished()).isTrue();
        assertThat(current.isProcessing()).isFalse();
        assertThat(current.getPublishedAt()).isNotNull();
        assertThat(current.getRetryCount()).isZero();
        assertThat(current.isFailed()).isFalse();
    }
}
