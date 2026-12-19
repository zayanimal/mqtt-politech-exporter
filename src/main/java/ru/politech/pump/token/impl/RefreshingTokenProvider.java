package ru.politech.pump.token.impl;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import ru.politech.pump.config.Config;
import ru.politech.pump.token.TokenProvider;

/** Токен, который обновляется через {@link TokenClient} после отказа авторизации. */
@Slf4j
@Singleton
@RequiredArgsConstructor(onConstructor_ = @Inject)
public class RefreshingTokenProvider implements TokenProvider {

    private final Config config;

    private final TokenClient tokenClient;

    /** Токен, полученный после отказа авторизации; null — используется исходный POLITECH_EXPORTER_MQTT_PASSWORD. */
    private volatile String refreshedToken;

    /** Флаг: последний CONNECT отклонён из-за авторизации — перед реконнектом нужен новый токен. */
    private volatile boolean authFailed = false;

    @Override
    public String currentToken() {
        val refreshed = refreshedToken;
        return refreshed != null ? refreshed : config.password();
    }

    @Override
    public void markAuthRejected() {
        authFailed = true;
    }

    @Override
    public void refreshIfNeeded() {
        if (!authFailed) {
            return;
        }
        try {
            refreshedToken = tokenClient.fetchToken();
            authFailed = false;
            log.info("Токен авторизации обновлён");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("Обновление токена прервано");
        } catch (Exception e) {
            log.warn("Не удалось обновить токен: {}", e.getMessage());
        }
    }
}
