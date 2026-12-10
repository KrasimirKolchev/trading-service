package com.krasimirkolchev.tradingservice.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.ClientHttpRequestFactorySettings;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Configuration
public class OKXRestClient {

    @Bean
    public RestClient okxRestClient(@Value("${okx.http.connect-timeout}") Duration connectTimeout,
                                    @Value("${okx.http.read-timeout}") Duration readTimeout) {
        ClientHttpRequestFactorySettings settings = ClientHttpRequestFactorySettings.defaults()
                .withConnectTimeout(connectTimeout)
                .withReadTimeout(readTimeout);

        ClientHttpRequestFactory factory = ClientHttpRequestFactoryBuilder.detect()
                .build(settings);
        return RestClient.builder().requestFactory(factory).build();
    }
}