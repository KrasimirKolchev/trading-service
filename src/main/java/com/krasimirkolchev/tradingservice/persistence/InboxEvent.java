package com.krasimirkolchev.tradingservice.persistence;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Entity
@Table(name = "inbox_events")
@Getter
@Setter
@NoArgsConstructor
public class InboxEvent {
    @Id
    @Column(name = "event_id", nullable = false)
    private String eventId;
    @Column(name = "received_at")
    private Instant receivedAt;

    public InboxEvent(String eventId) {
        this.eventId = eventId;
        this.receivedAt = Instant.now();
    }
}
