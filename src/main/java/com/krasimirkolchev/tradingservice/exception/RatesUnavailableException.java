package com.krasimirkolchev.tradingservice.exception;

public class RatesUnavailableException extends RuntimeException {
    public RatesUnavailableException(String message, Throwable cause) {
        super("Rates Service unavailable with provider: " + message, cause);
    }
}
