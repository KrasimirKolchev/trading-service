package com.krasimirkolchev.tradingservice.exception;

public class UnsupportedExchangeException extends RuntimeException {
    public UnsupportedExchangeException(String provider) {
        super("No exchange client registered for provider: " + provider);
    }
}
