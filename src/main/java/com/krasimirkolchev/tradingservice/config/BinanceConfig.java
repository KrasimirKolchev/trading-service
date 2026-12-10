package com.krasimirkolchev.tradingservice.config;

import com.binance.connector.client.common.ApiClient;
import com.binance.connector.client.common.configuration.ClientConfiguration;
import com.binance.connector.client.common.configuration.SignatureConfiguration;
import com.binance.connector.client.spot.rest.SpotRestApiUtil;
import com.binance.connector.client.spot.rest.api.SpotRestApi;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class BinanceConfig {
    @Value("${binance.demo.apiKey}")
    private String apiKey;
    @Value("${binance.demo.secretKey}")
    private String secretKey;
    @Value("${binance.demo.endpoint}")
    private String endpoint;

    @Bean
    public SpotRestApi getSpotRestApi() {
        SignatureConfiguration signatureConfiguration = new SignatureConfiguration();
        signatureConfiguration.setApiKey(apiKey);
        signatureConfiguration.setSecretKey(secretKey);

        ClientConfiguration clientConfiguration = new ClientConfiguration();
        clientConfiguration.setSignatureConfiguration(signatureConfiguration);
        clientConfiguration.setUrl(endpoint);

        ApiClient apiClient = SpotRestApiUtil.getDefaultClient(clientConfiguration);
        return new SpotRestApi(apiClient);
    }
}
