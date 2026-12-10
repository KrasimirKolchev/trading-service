package com.krasimirkolchev.tradingservice.exception;

public class InvalidSagaTransitionException extends RuntimeException {
    public InvalidSagaTransitionException(String currentStatus, String newStatus) {
        super("Invalid saga transition from " + currentStatus + " to " + newStatus);
    }

}
