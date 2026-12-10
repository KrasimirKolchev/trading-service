package com.krasimirkolchev.tradingservice.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krasimirkolchev.tradingservice.config.OKXRestClient;
import com.krasimirkolchev.tradingservice.dto.ExchangeOrderResponse;
import com.krasimirkolchev.tradingservice.enums.OrderStatus;
import com.krasimirkolchev.tradingservice.exception.ExchangeCommunicationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

@Slf4j
@Component
public class OKXClient implements ExchangeClient {
    private final String baseUrl;
    private final String orderPath;
    private final String apiKey;
    private final String secretKey;
    private final String passphrase;
    private final boolean simulated;
    private static final DateTimeFormatter TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC);
    // OKX "system busy / service unavailable" codes: outcome unknown, not a definite rejection
    private static final Set<String> TRANSIENT_CODES = Set.of("50001", "50004", "50013", "50026");
    private static final int FILL_POLL_ATTEMPTS = 5;
    private static final long FILL_POLL_DELAY_MS = 200;

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    @Autowired
    public OKXClient(@Qualifier("okxRestClient") RestClient restClient,
                     @Value("${exchange.okx.base-url}") String baseUrl,
                     @Value("${exchange.okx.orderPath-url}") String orderPath,
                     @Value("${exchange.okx.api-key}") String apiKey,
                     @Value("${exchange.okx.secret-key}") String secretKey,
                     @Value("${exchange.okx.passphrase}") String passphrase,
                     @Value("${exchange.okx.simulated}") boolean simulated,
                     ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.baseUrl = baseUrl;
        this.orderPath = orderPath;
        this.apiKey = apiKey;
        this.secretKey = secretKey;
        this.passphrase = passphrase;
        this.simulated = simulated;
        this.objectMapper = objectMapper;
    }

    @Override
    public String getProvider() {
        return "OKX";
    }

    @Override
    public ExchangeOrderResponse placeMarketOrder(String baseCurrency,
                                                  String quoteCurrency,
                                                  String side,
                                                  Double quantity,
                                                  String sagaId) {
        String symbol = formatSymbol(baseCurrency, quoteCurrency);
        boolean buy = "BUY".equalsIgnoreCase(side);
        String clOrdId = toClientOrderId(sagaId);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("instId", symbol);
        body.put("tdMode", "cash");
        body.put("side", side.toLowerCase());
        body.put("ordType", "market");
        // BUY amount is in quote currency (matches saga semantics), SELL amount is in base currency
        body.put("tgtCcy", buy ? "quote_ccy" : "base_ccy");
        body.put("sz", BigDecimal.valueOf(quantity).toPlainString());
        body.put("clOrdId", clOrdId);

        JsonNode root = send("POST", orderPath, toJson(body));
        JsonNode data = root.path("data").path(0);
        String code = root.path("code").asText();
        String sCode = data.path("sCode").asText("0");

        if (!"0".equals(code) || !"0".equals(sCode)) {
            String errCode = !"0".equals(sCode) ? sCode : code;
            String errMsg = data.path("sMsg").asText(root.path("msg").asText());
            if (TRANSIENT_CODES.contains(errCode)) {
                throw new ExchangeCommunicationException("OKX unavailable " + errCode + ": " + errMsg, null);
            }
            log.warn("OKX rejected order clOrdId={} code={} msg={}", clOrdId, errCode, errMsg);
            return new ExchangeOrderResponse(null, clOrdId, BigDecimal.ZERO, BigDecimal.ZERO, OrderStatus.REJECTED);
        }

        // The place-order ack has no fill data, so read the order until it reaches a terminal state
        Long ordId = Long.parseLong(data.path("ordId").asText());
        ExchangeOrderResponse last = null;
        for (int i = 0; i < FILL_POLL_ATTEMPTS; i++) {
            last = getOrder(baseCurrency, quoteCurrency, ordId, clOrdId);
            if (last != null && isTerminal(last.getStatus())) {
                return last;
            }
            sleep(FILL_POLL_DELAY_MS);
        }
        if (last != null) {
            return last;
        }
        throw new ExchangeCommunicationException(
                "OKX order " + ordId + " accepted but its state could not be read", null);
    }

    @Override
    public ExchangeOrderResponse getOrder(String baseCurrency,
                                          String quoteCurrency,
                                          Long orderId,
                                          String clientOrderId) {
        String symbol = formatSymbol(baseCurrency, quoteCurrency);
        StringBuilder path = new StringBuilder(orderPath).append("?instId=").append(symbol);
        if (orderId != null) {
            path.append("&ordId=").append(orderId);
        } else if (clientOrderId != null) {
            path.append("&clOrdId=").append(toClientOrderId(clientOrderId));
        } else {
            throw new IllegalArgumentException("orderId or clientOrderId is required");
        }

        JsonNode root = send("GET", path.toString(), "");
        String code = root.path("code").asText();

        if ("51603".equals(code)) { // order does not exist
            return null;
        }
        if (!"0".equals(code)) {
            if (TRANSIENT_CODES.contains(code)) {
                throw new ExchangeCommunicationException("OKX unavailable " + code, null);
            }
            throw new IllegalStateException("OKX getOrder failed: " + code + " " + root.path("msg").asText());
        }
        JsonNode order = root.path("data").path(0);
        return order.isMissingNode() ? null : toResponse(order);
    }

    private String formatSymbol(String baseCurrency, String quoteCurrency) {
        return baseCurrency + "-" + quoteCurrency;
    }

    private ExchangeOrderResponse toResponse(JsonNode o) {
        BigDecimal filled = decimal(o.path("accFillSz")); // base currency for spot
        BigDecimal avgPx = decimal(o.path("avgPx"));
        BigDecimal quoteQty = filled.multiply(avgPx);     // quote amount spent/received

        String baseCcy = o.path("instId").asText().split("-")[0];
        if (baseCcy.equalsIgnoreCase(o.path("feeCcy").asText())) {
            filled = filled.add(decimal(o.path("fee")));
        }

        return new ExchangeOrderResponse(
                Long.parseLong(o.path("ordId").asText()),
                o.path("clOrdId").asText(),
                filled,
                quoteQty,
                mapStatus(o.path("state").asText()));
    }

    private OrderStatus mapStatus(String state) {
        return switch (state) {
            case "filled" -> OrderStatus.FILLED;
            case "partially_filled" -> OrderStatus.PARTIALLY_FILLED;
            case "canceled", "mmp_canceled" -> OrderStatus.CANCELED;
            default -> OrderStatus.NEW; // "live"
        };
    }

    private boolean isTerminal(OrderStatus status) {
        return status == OrderStatus.FILLED || status == OrderStatus.CANCELED || status == OrderStatus.REJECTED;
    }

    private JsonNode send(String method, String requestPath, String body) {
        String timestamp = TIMESTAMP.format(Instant.now());
        String sign = sign(timestamp + method + requestPath + body);

        try {
            RestClient.RequestBodySpec spec = restClient
                    .method(HttpMethod.valueOf(method))
                    .uri(URI.create(baseUrl + requestPath))
                    .header("OK-ACCESS-KEY", apiKey)
                    .header("OK-ACCESS-SIGN", sign)
                    .header("OK-ACCESS-TIMESTAMP", timestamp)
                    .header("OK-ACCESS-PASSPHRASE", passphrase)
                    .header("Content-Type", "application/json");
            if (simulated) {
                spec.header("x-simulated-trading", "1");
            }
            if (!body.isEmpty()) {
                spec.body(body);
            }
            String response = spec.retrieve().body(String.class);

            return objectMapper.readTree(response);
        } catch (RestClientResponseException e) {
            HttpStatusCode status = e.getStatusCode();
            if (status.is5xxServerError() || e.getResponseBodyAsString().isBlank()) {
                throw new ExchangeCommunicationException("OKX HTTP " + status.value(), e);
            }
            return readTree(e.getResponseBodyAsString()); // 4xx still carries an OKX error body
        } catch (RestClientException e) {
            throw new ExchangeCommunicationException("OKX request failed: " + e.getMessage(), e);
        } catch (Exception e) {
            throw new ExchangeCommunicationException("OKX response unreadable", e);
        }
    }

    private String sign(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secretKey.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return Base64.getEncoder().encodeToString(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("Unable to sign OKX request", e);
        }
    }

    /**
     * OKX clOrdId: alphanumeric only, max 32 chars. A UUID without dashes fits exactly.
     */
    private String toClientOrderId(String sagaId) {
        String id = sagaId.replace("-", "");
        return id.length() > 32 ? id.substring(0, 32) : id;
    }

    private BigDecimal decimal(JsonNode node) {
        String text = node.asText("");
        return text.isBlank() ? BigDecimal.ZERO : new BigDecimal(text);
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("Unable to serialize OKX request", e);
        }
    }

    private JsonNode readTree(String json) {
        try {
            return objectMapper.readTree(json);
        } catch (Exception e) {
            throw new ExchangeCommunicationException("OKX error body unreadable", e);
        }
    }

    private void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }
}