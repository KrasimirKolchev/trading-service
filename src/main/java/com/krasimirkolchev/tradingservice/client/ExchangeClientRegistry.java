package com.krasimirkolchev.tradingservice.client;

import com.krasimirkolchev.tradingservice.exception.UnsupportedExchangeException;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class ExchangeClientRegistry {
    private final Map<String, ExchangeClient> clients;

    public ExchangeClientRegistry(List<ExchangeClient> exchangeClients) {
        this.clients = exchangeClients.stream()
                .collect(Collectors.toUnmodifiableMap(
                        c -> {
                            String provider = c.getProvider();
                            if (provider == null || provider.isBlank()) {
                                throw new IllegalArgumentException(
                                        "ExchangeClient provider must not be null or blank: " + c.getClass().getName());
                            }
                            return provider.toUpperCase(Locale.ROOT);
                        },
                        Function.identity()));
    }

    public ExchangeClient get(String provider) {
        ExchangeClient client = provider == null ? null : clients.get(provider.toUpperCase(Locale.ROOT));
        if (client == null) {
            throw new UnsupportedExchangeException(provider);
        }
        return client;
    }
}