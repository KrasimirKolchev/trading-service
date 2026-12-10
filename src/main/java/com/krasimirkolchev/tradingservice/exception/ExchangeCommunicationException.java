package com.krasimirkolchev.tradingservice.exception;

public class ExchangeCommunicationException extends RuntimeException {
    public ExchangeCommunicationException(String message, Throwable cause) {
        super(message, cause);
    }
}
