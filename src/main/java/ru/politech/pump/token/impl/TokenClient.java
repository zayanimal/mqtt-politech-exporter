package ru.politech.pump.token.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.inject.Singleton;
import lombok.RequiredArgsConstructor;
import lombok.val;
import ru.politech.pump.config.Config;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * Получает новый токен авторизации по HTTP: POST {email, password} → account.token.
 * Сообщения об ошибках не содержат пароль, токен и тело ответа.
 */
@Singleton
@RequiredArgsConstructor(onConstructor_ = @Inject)
public class TokenClient {

    private static final String TOKEN_POINTER = "/account/token";

    private final Config config;

    private final HttpClient http;

    private final ObjectMapper mapper;

    @Named("tokenRequestTimeout")
    private final Duration requestTimeout;

    /**
     * Выполняет логин и возвращает токен.
     * @throws IOException если запрос не удался или ответ не содержит токен
     */
    public String fetchToken() throws IOException, InterruptedException {
        val body = mapper.writeValueAsString(Map.of("email", config.authEmail(), "password", config.authPassword()));
        val request = HttpRequest.newBuilder(URI.create(config.authUrl()))
            .timeout(requestTimeout)
            .header("Content-Type", "application/json")
            .header("Accept-Encoding", "gzip")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build();

        val response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());

        val status = response.statusCode();

        if (status < 200 || status >= 300) {
            response.body().close();
            throw new IOException("Сервер авторизации ответил статусом " + status);
        }

        val json = readJson(response);

        if (json.path("status").isBoolean() && !json.path("status").asBoolean()) {
            throw new IOException("Сервер авторизации отклонил логин (status=false)");
        }

        val token = json.at(TOKEN_POINTER);

        if (!token.isTextual() || token.asText().isBlank()) {
            throw new IOException("В ответе сервера авторизации нет токена");
        }

        return token.asText();
    }

    /** Читает тело ответа как JSON, при необходимости распаковывая gzip. */
    private JsonNode readJson(HttpResponse<InputStream> response) throws IOException {
        val gzip = response.headers().firstValue("Content-Encoding").filter("gzip"::equalsIgnoreCase).isPresent();

        try (val raw = response.body(); val in = gzip ? new GZIPInputStream(raw) : raw) {
            return mapper.readTree(in);
        } catch (IOException e) {
            throw new IOException("Ответ сервера авторизации не является корректным JSON");
        }
    }
}
