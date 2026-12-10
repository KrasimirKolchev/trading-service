package com.krasimirkolchev.tradingservice.unitTests;

import com.krasimirkolchev.tradingservice.client.ExchangeClient;
import com.krasimirkolchev.tradingservice.client.ExchangeClientRegistry;
import com.krasimirkolchev.tradingservice.exception.UnsupportedExchangeException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ExchangeClientRegistryTest {

    private ExchangeClient clientFor(String provider) {
        ExchangeClient client = mock(ExchangeClient.class);
        when(client.getProvider()).thenReturn(provider);
        return client;
    }

    @Test
    void get_returnsClientMatchingProviderCaseInsensitively() {
        ExchangeClient binance = clientFor("BINANCE");
        ExchangeClient okx = clientFor("OKX");
        ExchangeClientRegistry registry = new ExchangeClientRegistry(List.of(binance, okx));

        assertThat(registry.get("BINANCE")).isSameAs(binance);
        assertThat(registry.get("okx")).isSameAs(okx);
    }

    @Test
    void get_unknownOrNullProvider_throwsUnsupportedExchange() {
        ExchangeClientRegistry registry = new ExchangeClientRegistry(List.of(clientFor("BINANCE")));

        assertThatThrownBy(() -> registry.get("KRAKEN")).isInstanceOf(UnsupportedExchangeException.class);
        assertThatThrownBy(() -> registry.get(null)).isInstanceOf(UnsupportedExchangeException.class);
    }

    @Test
    void constructor_duplicateProviders_failsFast() {
        assertThatThrownBy(() -> new ExchangeClientRegistry(List.of(clientFor("OKX"), clientFor("okx"))))
                .isInstanceOf(IllegalStateException.class);
    }
}