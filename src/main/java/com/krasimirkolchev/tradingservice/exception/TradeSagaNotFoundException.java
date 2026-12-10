package com.krasimirkolchev.tradingservice.exception;

public class TradeSagaNotFoundException extends RuntimeException {
    public TradeSagaNotFoundException(String message) {
        super(message);
    }
}
