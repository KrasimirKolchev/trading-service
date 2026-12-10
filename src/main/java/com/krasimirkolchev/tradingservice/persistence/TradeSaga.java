package com.krasimirkolchev.tradingservice.persistence;

import com.krasimirkolchev.tradingservice.enums.OrderStatus;
import com.krasimirkolchev.tradingservice.enums.SagaStatus;
import com.krasimirkolchev.tradingservice.enums.TradeSide;
import com.krasimirkolchev.tradingservice.enums.TradeType;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;

@Entity
@Table(name = "trade_saga")
@Getter
@Setter
@NoArgsConstructor
public class TradeSaga {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String sagaId;
    @Column(name = "keycloak_id", nullable = false)
    private String keycloakId;
    @Column(name = "base_currency", nullable = false)
    private String baseCurrency;
    @Column(name = "quote_currency", nullable = false)
    private String quoteCurrency;
    @Enumerated(EnumType.STRING)
    @Column(name = "trade_side", nullable = false)
    private TradeSide tradeSide;
    @Enumerated(EnumType.STRING)
    @Column(name = "trade_type", nullable = false)
    private TradeType tradeType;
    @Column(name = "amount", nullable = false)
    private BigDecimal amount;
    @Column(name = "executed_qty")
    private BigDecimal executedQty;
    @Column(name = "quote_qty")
    private BigDecimal quoteQty;
    @Column(name = "saga_status", nullable = false)
    @Enumerated(EnumType.STRING)
    private SagaStatus sagaStatus;
    @Column(name = "provider", nullable = false)
    private String provider;
    @Column(name = "exchange_order_id")
    private Long exchangeOrderId;
    @Column(name = "client_order_id")
    private String clientOrderId;
    @Column(name = "execution_started_at")
    private Instant executionStartedAt;
    @Column(name = "failure_reason")
    private String failureReason;
    @Enumerated(EnumType.STRING)
    @Column(name = "order_status")
    private OrderStatus orderStatus;
    @Column(name = "compensation_retry_count", nullable = false)
    private int compensationRetryCount = 0;
    @Column(name = "last_compensation_attempt")
    private Instant lastCompensationAttempt;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
    @Version
    private Long version;

    public TradeSaga(
            String keycloakId,
            String baseCurrency,
            String quoteCurrency,
            TradeSide tradeSide,
            TradeType tradeType,
            BigDecimal amount,
            SagaStatus sagaStatus,
            String provider,
            OrderStatus orderStatus,
            Instant createdAt,
            Instant updatedAt) {
        this.keycloakId = keycloakId;
        this.baseCurrency = baseCurrency;
        this.quoteCurrency = quoteCurrency;
        this.tradeSide = tradeSide;
        this.tradeType = tradeType;
        this.amount = amount;
        this.sagaStatus = sagaStatus;
        this.provider = provider;
        this.orderStatus = orderStatus;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }
}
