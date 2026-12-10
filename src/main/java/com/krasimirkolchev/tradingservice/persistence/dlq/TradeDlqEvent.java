package com.krasimirkolchev.tradingservice.persistence.dlq;

import com.krasimirkolchev.apicommon.enums.TradeEventType;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Entity
@Table(name = "trade_dlq_events")
@Getter
@Setter
@NoArgsConstructor
@RequiredArgsConstructor
@EqualsAndHashCode
public class TradeDlqEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @NonNull
    private String eventId;
    @NonNull
    @Column(name = "saga_id", nullable = false)
    private String sagaId;
    @NonNull
    @Enumerated(EnumType.STRING)
    private TradeEventType tradeEventType;
    @NonNull
    @Column(name = "topic", nullable = false)
    private String topic;
    @NonNull
    @Column(columnDefinition = "TEXT", nullable = false)
    private String payload;
    @NonNull
    @Column(name = "error_message", nullable = false)
    private String errorMessage;
    @Column(name = "failed_at")
    private Instant failedAt;
    @Column(nullable = false)
    private boolean reprocessed;
}
