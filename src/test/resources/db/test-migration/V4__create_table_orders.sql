CREATE TABLE orders (
    `id`                          VARCHAR(36) NOT NULL,
    `keycloak_id`                 VARCHAR(36) NOT NULL,
    `symbol`                      VARCHAR(36) NOT NULL,
    `order_id`                    BIGINT NOT NULL,
    `order_list_id`               BIGINT,
    `client_order_id`             VARCHAR(36) NOT NULL,
    `transaction_time`            BIGINT NOT NULL,
    `price`                       NUMERIC(38, 18) NOT NULL,
    `orig_qty`                    NUMERIC(38, 18),
    `executed_qty`                NUMERIC(38, 18) NOT NULL,
    `orig_quote_order_qty`        NUMERIC(38, 18),
    `cumulative_quote_qty`        NUMERIC(38, 18),
    `order_status`                VARCHAR(50) NOT NULL,
    `time_in_force`               VARCHAR(50),
    `trade_type`                  VARCHAR(50) NOT NULL,
    `trade_side`                  VARCHAR(50) NOT NULL,
    `working_time`                BIGINT,
    `self_trade_prevention_mode`  VARCHAR(50),

    CONSTRAINT pk_orders PRIMARY KEY (id)
);

CREATE INDEX idx_orders_keycloak_id
    ON orders (keycloak_id);

CREATE INDEX idx_orders_symbol
    ON orders (symbol);

CREATE INDEX idx_orders_order_id
    ON orders (order_id);

CREATE INDEX idx_orders_keycloak_id_symbol
    ON orders (keycloak_id, symbol);
