package com.krasimirkolchev.tradingservice.unitTests;

import com.krasimirkolchev.tradingservice.dto.TradeRequest;
import com.krasimirkolchev.tradingservice.dto.TradeResponse;
import com.krasimirkolchev.tradingservice.enums.SagaStatus;
import com.krasimirkolchev.tradingservice.enums.TradeSide;
import com.krasimirkolchev.tradingservice.enums.TradeType;
import com.krasimirkolchev.tradingservice.exception.TradeSagaNotFoundException;
import com.krasimirkolchev.tradingservice.messaging.TradeEventOutboxService;
import com.krasimirkolchev.tradingservice.persistence.TradeSaga;
import com.krasimirkolchev.tradingservice.persistence.TradeSagaRepository;
import com.krasimirkolchev.tradingservice.service.TradeServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static com.krasimirkolchev.tradingservice.common.TradeTestsCommon.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TradeServiceImplTest {
    @Mock
    private TradeSagaRepository sagaRepository;
    @Mock
    private TradeEventOutboxService outboxService;
    @InjectMocks
    private TradeServiceImpl tradeService;


    private TradeRequest sampleRequest() {
        return new TradeRequest(
                "BTC",
                "USDT",
                BigDecimal.valueOf(0.5),
                TradeSide.BUY,
                TradeType.MARKET,
                "BINANCE");
    }

    @Test
    void executeTrade_persistsSagaInCreatedStatusWithRequestFields() {
        TradeRequest request = sampleRequest();
        when(sagaRepository.saveAndFlush(any(TradeSaga.class))).thenAnswer(invocation -> {
            TradeSaga saga = invocation.getArgument(0);
            saga.setSagaId(SAGA_ID);
            return saga;
        });

        tradeService.executeTrade(request, KEYCLOAK_ID);

        ArgumentCaptor<TradeSaga> captor = ArgumentCaptor.forClass(TradeSaga.class);
        verify(sagaRepository).saveAndFlush(captor.capture());
        TradeSaga saved = captor.getValue();

        assertThat(saved.getKeycloakId()).isEqualTo(KEYCLOAK_ID);
        assertThat(saved.getBaseCurrency()).isEqualTo("BTC");
        assertThat(saved.getQuoteCurrency()).isEqualTo("USDT");
        assertThat(saved.getAmount()).isEqualByComparingTo(BigDecimal.valueOf(0.5));
        assertThat(saved.getTradeSide()).isEqualTo(TradeSide.BUY);
        assertThat(saved.getTradeType()).isEqualTo(TradeType.MARKET);
        assertThat(saved.getSagaStatus()).isEqualTo(SagaStatus.CREATED);
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getUpdatedAt()).isNotNull();
    }

    @Test
    void executeTrade_publishesTradeRequestedOutboxEvent() {
        when(sagaRepository.saveAndFlush(any(TradeSaga.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        tradeService.executeTrade(sampleRequest(), KEYCLOAK_ID);

        verify(outboxService, times(1)).saveTradeRequested(any(TradeSaga.class));
    }

    @Test
    void executeTrade_returnsResponseWithSagaIdAndCreatedStatus() {
        when(sagaRepository.saveAndFlush(any(TradeSaga.class))).thenAnswer(invocation -> {
            TradeSaga saga = invocation.getArgument(0);
            saga.setSagaId(SAGA_ID);
            return saga;
        });

        TradeResponse response = tradeService.executeTrade(sampleRequest(), KEYCLOAK_ID);

        assertThat(response.sagaId()).isEqualTo(SAGA_ID);
        assertThat(response.status()).isEqualTo(SagaStatus.CREATED.name());
    }

    @Test
    void getTradeStatus_existingSaga_returnsCurrentStatus() {
        TradeSaga saga = createSaga(SagaStatus.EXECUTING);
        when(sagaRepository.findById(SAGA_ID)).thenReturn(Optional.of(saga));

        TradeResponse response = tradeService.getTradeStatus(SAGA_ID, KEYCLOAK_ID);

        assertThat(response.sagaId()).isEqualTo(SAGA_ID);
        assertThat(response.status()).isEqualTo(SagaStatus.EXECUTING.name());
    }

    @Test
    void getTradeStatus_missingSaga_throwsTradeSagaNotFoundException() {
        when(sagaRepository.findById("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> tradeService.getTradeStatus("missing", "test"))
                .isInstanceOf(TradeSagaNotFoundException.class);
    }
}