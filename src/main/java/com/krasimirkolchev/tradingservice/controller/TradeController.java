package com.krasimirkolchev.tradingservice.controller;

import com.krasimirkolchev.tradingservice.dto.TradeOrderResponse;
import com.krasimirkolchev.tradingservice.dto.TradeRequest;
import com.krasimirkolchev.tradingservice.dto.TradeResponse;
import com.krasimirkolchev.tradingservice.service.TradeService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/trade")
public class TradeController {
    private final TradeService tradeService;

    @Autowired
    public TradeController(TradeService tradeService) {
        this.tradeService = tradeService;
    }

    @PostMapping("/marketOrder")
    public TradeResponse marketOrder(@Valid @RequestBody TradeRequest tradeRequest, @AuthenticationPrincipal Jwt jwt) {
        TradeResponse tradeResponse = tradeService.executeTrade(tradeRequest, jwt.getSubject());
        return tradeResponse;
    }

    @GetMapping("/getOrder/{sagaId}")
    public TradeResponse getStatus(@PathVariable String sagaId, @AuthenticationPrincipal Jwt jwt) {
        return tradeService.getTradeStatus(sagaId, jwt.getSubject());
    }

    @GetMapping("/orders")
    @Validated
    public Page<TradeOrderResponse> getOrders(@AuthenticationPrincipal Jwt jwt,
                                              @RequestParam(defaultValue = "0") @Min(0) int page,
                                              @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return tradeService.getTrades(jwt.getSubject(), page, size);
    }

}
