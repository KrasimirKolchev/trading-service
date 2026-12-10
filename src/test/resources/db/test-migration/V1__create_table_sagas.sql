CREATE TABLE `trade_saga` (
    `saga_id`                   VARCHAR(36) PRIMARY KEY,
    `keycloak_id`               VARCHAR(36) NOT NULL,
    `base_currency`             VARCHAR(10) NOT NULL,
    `quote_currency`            VARCHAR(10) NOT NULL,
    `trade_side`                VARCHAR(40) NOT NULL,
    `trade_type`                VARCHAR(40) NOT NULL,
    `amount`                    DECIMAL(38,18) NOT NULL,
    `executed_qty`              DECIMAL(38,18),
    `quote_qty`                 DECIMAL(38,18),
    `saga_status`               VARCHAR(40) NOT NULL,
    `provider`                  VARCHAR(40) NOT NULL,
    `exchange_order_id`         BIGINT,
    `client_order_id`           VARCHAR(40),
    `execution_started_at`      DATETIME(6),
    `failure_reason`            VARCHAR(500),
    `order_status`              VARCHAR(32),
    `compensation_retry_count`  INT NOT NULL DEFAULT 0,
    `last_compensation_attempt` DATETIME(6),
    `created_at`                DATETIME(6) NOT NULL,
    `updated_at`                DATETIME(6) NOT NULL,
    `version`                   BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX `idx_trade_saga_status` ON `trade_saga`(`saga_status`);

CREATE INDEX `idx_trade_saga_updated` ON `trade_saga`(`updated_at`);

CREATE INDEX `idx_trade_saga_keycloak_created` ON `trade_saga`(`keycloak_id`, `created_at` DESC);