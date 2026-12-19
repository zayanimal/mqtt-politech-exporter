package ru.politech.pump.service.token;

import lombok.val;
import org.junit.jupiter.api.DisplayName;
import ru.politech.pump.config.Config;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ru.politech.pump.token.impl.RefreshingTokenProvider;
import ru.politech.pump.token.impl.StaticTokenProvider;
import ru.politech.pump.token.impl.TokenClient;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TokenProvidersTest {

    @Mock
    TokenClient tokenClient;

    Config config = new Config("localhost", 8883, "user1", "pw", null, 9400, 45, "d1", 10, "url", null, null);

    @Test
    @DisplayName("без отказа авторизации токен не запрашивается")
    void noRefreshWithoutRejection() throws Exception {
        val provider = new RefreshingTokenProvider(config, tokenClient);

        provider.refreshIfNeeded();

        assertEquals("pw", provider.currentToken());
        verify(tokenClient, never()).fetchToken();
    }

    @Test
    @DisplayName("отказ авторизации → новый токен, повторно не запрашивается")
    void rejectionRefreshesOnce() throws Exception {
        when(tokenClient.fetchToken()).thenReturn("new-token");
        val provider = new RefreshingTokenProvider(config, tokenClient);

        provider.markAuthRejected();
        provider.refreshIfNeeded();
        provider.refreshIfNeeded();

        assertEquals("new-token", provider.currentToken());
        verify(tokenClient, times(1)).fetchToken();
    }

    @Test
    @DisplayName("ошибка получения → прежний токен, повтор при следующем проходе")
    void fetchFailureKeepsTokenAndRetries() throws Exception {
        when(tokenClient.fetchToken()).thenThrow(new IOException("auth down")).thenReturn("new-token");
        val provider = new RefreshingTokenProvider(config, tokenClient);

        provider.markAuthRejected();
        provider.refreshIfNeeded();
        assertEquals("pw", provider.currentToken());

        provider.refreshIfNeeded();
        assertEquals("new-token", provider.currentToken());
        verify(tokenClient, times(2)).fetchToken();
    }

    @Test
    @DisplayName("прерывание при получении → токен прежний, флаг прерывания восстановлен")
    void interruptionRestoresFlag() throws Exception {
        when(tokenClient.fetchToken()).thenThrow(new InterruptedException());
        val provider = new RefreshingTokenProvider(config, tokenClient);

        provider.markAuthRejected();
        provider.refreshIfNeeded();

        assertEquals("pw", provider.currentToken());
        assertEquals(true, Thread.interrupted()); // сбрасываем флаг для остальных тестов
    }

    @Test
    @DisplayName("обновление не настроено → токен постоянный")
    void staticProviderNeverChanges() {
        val provider = new StaticTokenProvider(config);

        provider.markAuthRejected();
        provider.refreshIfNeeded();

        assertEquals("pw", provider.currentToken());
        verifyNoInteractions(tokenClient);
    }
}
