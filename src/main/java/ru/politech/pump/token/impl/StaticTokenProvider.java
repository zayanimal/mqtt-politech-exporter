package ru.politech.pump.token.impl;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ru.politech.pump.config.Config;
import ru.politech.pump.token.TokenProvider;

/** Постоянный токен: автообновление отключено (POLITECH_EXPORTER_AUTH_EMAIL/POLITECH_EXPORTER_AUTH_PASSWORD не заданы). */
@Slf4j
@Singleton
@RequiredArgsConstructor(onConstructor_ = @Inject)
public class StaticTokenProvider implements TokenProvider {

    private final Config config;

    @Override
    public String currentToken() {
        return config.password();
    }

    @Override
    public void markAuthRejected() {
        log.warn("Брокер отклонил авторизацию, но обновление токена не настроено (POLITECH_EXPORTER_AUTH_EMAIL/POLITECH_EXPORTER_AUTH_PASSWORD)");
    }

    @Override
    public void refreshIfNeeded() {
        // обновление не настроено
    }
}
