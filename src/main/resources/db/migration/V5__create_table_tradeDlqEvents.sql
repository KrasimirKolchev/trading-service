CREATE TABLE `trade_dlq_events` (
    `event_id`         VARCHAR(36) NOT NULL,
    `saga_id`          VARCHAR(36),
    `trade_event_type` VARCHAR(100),
    `topic`            VARCHAR(255),
    `payload`          TEXT,
    `error_message`    TEXT,
    `failed_at`        DATETIME(6),
    `reprocessed`      BOOLEAN NOT NULL DEFAULT FALSE,

    PRIMARY KEY (`event_id`)
);