package com.krasimirkolchev.tradingservice.persistence;

import com.krasimirkolchev.tradingservice.enums.OrderStatus;
import com.krasimirkolchev.tradingservice.enums.TradeSide;
import com.krasimirkolchev.tradingservice.enums.TradeType;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

@Entity
@Table(name = "orders")
@NoArgsConstructor
@Getter
@Setter
@EqualsAndHashCode
public class Order {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;
    @Column(name = "keycloak_id", nullable = false)
    private String keycloakId;
    @Column(name = "symbol", nullable = false)
    private String symbol;
    @Column(name = "order_id", nullable = false)
    private Long orderId;
    @Column(name = "order_list_id")
    private Long orderListId;
    @Column(name = "client_order_id", nullable = false)
    private String clientOrderId;
    @Column(name = "transaction_time", nullable = false)
    private Long transactTime;
    @Column(name = "price", nullable = false)
    private BigDecimal price;
    @Column(name = "orig_qty")
    private BigDecimal origQty;
    @Column(name = "executed_qty")
    private BigDecimal executedQty;
    @Column(name = "orig_quote_order_qty")
    private BigDecimal origQuoteOrderQty;
    @Column(name = "cumulative_quote_qty")
    private BigDecimal cumulativeQuoteQty;
    @Column(name = "order_status", nullable = false)
    @Enumerated(EnumType.STRING)
    private OrderStatus status;
    @Column(name = "time_in_force")
    private String timeInForce;
    @Column(name = "trade_type", nullable = false)
    @Enumerated(EnumType.STRING)
    private TradeType type;
    @Column(name = "trade_side", nullable = false)
    @Enumerated(EnumType.STRING)
    private TradeSide side;
    @Column(name = "working_time")
    private Long workingTime;
    @Column(name = "self_trade_prevention_mode")
    private String selfTradePreventionMode;

    public Order(
            String keycloakId,
            String symbol,
            Long orderId,
            BigDecimal executedQty,
            OrderStatus status,
            TradeType type,
            TradeSide side) {
        this.keycloakId = keycloakId;
        this.symbol = symbol;
        this.orderId = orderId;
        this.executedQty = executedQty;
        this.status = status;
        this.type = type;
        this.side = side;
    }
}

