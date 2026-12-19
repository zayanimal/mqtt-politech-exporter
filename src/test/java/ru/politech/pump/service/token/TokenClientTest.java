package ru.politech.pump.service.token;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;

import lombok.val;
import ru.politech.pump.config.Config;
import ru.politech.pump.token.impl.TokenClient;

import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Тесты TokenClient на локальном HttpServer. */
class TokenClientTest {

    private static final String OK = "{\"account\":{\"token\":\"abc\"},\"message\":\"Logged In\",\"status\":true}";

    private final ObjectMapper mapper = new ObjectMapper();
    private HttpServer server;

    private final AtomicReference<String> method = new AtomicReference<>();
    private final AtomicReference<String> contentType = new AtomicReference<>();
    private final AtomicReference<String> body = new AtomicReference<>();

    private volatile int status = 200;
    private volatile String response = OK;
    private volatile boolean gzip = false;
    private volatile long delayMs = 0;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/login", ex -> {
            method.set(ex.getRequestMethod());
            contentType.set(ex.getRequestHeaders().getFirst("Content-Type"));
            body.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            try {
                if (delayMs > 0) {
                    Thread.sleep(delayMs);
                }
            } catch (InterruptedException ignored) {
                // сервер тестовый
            }
            byte[] out = response.getBytes(StandardCharsets.UTF_8);
            if (gzip) {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                try (GZIPOutputStream g = new GZIPOutputStream(bos)) {
                    g.write(out);
                }
                out = bos.toByteArray();
                ex.getResponseHeaders().add("Content-Encoding", "gzip");
            }
            try {
                ex.sendResponseHeaders(status, out.length == 0 ? -1 : out.length);
                if (out.length > 0) {
                    ex.getResponseBody().write(out);
                }
            } catch (IOException ignored) {
                // клиент мог уйти по таймауту
            } finally {
                ex.close();
            }
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private Config config(String email, String password) {
        val url = "http://127.0.0.1:" + server.getAddress().getPort() + "/login";
        return new Config("localhost", 8883, "user1", "pw", null, 9400, 45, "d1", 10, url, email, password);
    }

    private TokenClient client(String email, String password) {
        return client(email, password, HttpClient.newHttpClient());
    }

    private TokenClient client(String email, String password, HttpClient http) {
        return new TokenClient(config(email, password), http, new ObjectMapper(), Duration.ofSeconds(10));
    }

    @Test
    @DisplayName("успешный логин → токен; запрос POST с JSON-телом")
    void successfulLogin() throws Exception {
        assertEquals("abc", client("a@b.c", "secret").fetchToken());

        assertEquals("POST", method.get());
        assertEquals("application/json", contentType.get());
        JsonNode sent = mapper.readTree(body.get());
        assertEquals("a@b.c", sent.get("email").asText());
        assertEquals("secret", sent.get("password").asText());
    }

    @Test
    @DisplayName("спецсимволы в учётных данных → тело остаётся корректным JSON")
    void specialCharacters() throws Exception {
        String password = "p\"a\\ss\n'юникод'";
        client("a\"b@c", password).fetchToken();

        JsonNode sent = mapper.readTree(body.get());
        assertEquals("a\"b@c", sent.get("email").asText());
        assertEquals(password, sent.get("password").asText());
    }

    @Test
    @DisplayName("ответ в gzip → распаковывается")
    void gzipResponse() throws Exception {
        gzip = true;
        assertEquals("abc", client("e", "p").fetchToken());
    }

    @Test
    @DisplayName("статус 401 → исключение с кодом, без пароля и тела")
    void unauthorized() {
        status = 401;
        response = "{\"message\":\"secret-body\"}";

        IOException e = assertThrows(IOException.class, () -> client("e", "pass-123").fetchToken());
        assertTrue(e.getMessage().contains("401"));
        assertFalse(e.getMessage().contains("pass-123"));
        assertFalse(e.getMessage().contains("secret-body"));
    }

    @Test
    @DisplayName("статус 500 → исключение")
    void serverError() {
        status = 500;
        IOException e = assertThrows(IOException.class, () -> client("e", "p").fetchToken());
        assertTrue(e.getMessage().contains("500"));
    }

    @Test
    @DisplayName("невалидный JSON → исключение")
    void invalidJson() {
        response = "это не json";
        assertThrows(IOException.class, () -> client("e", "p").fetchToken());
    }

    @Test
    @DisplayName("нет account.token → исключение")
    void noToken() {
        for (String r : new String[] {"{}", "{\"account\":{}}", "{\"account\":{\"token\":123}}"}) {
            response = r;
            assertThrows(IOException.class, () -> client("e", "p").fetchToken(), r);
        }
    }

    @Test
    @DisplayName("пустой токен → исключение")
    void emptyToken() {
        response = "{\"account\":{\"token\":\"\"},\"status\":true}";
        assertThrows(IOException.class, () -> client("e", "p").fetchToken());
    }

    @Test
    @DisplayName("status:false → исключение, даже если токен есть")
    void statusFalse() {
        response = "{\"account\":{\"token\":\"abc\"},\"status\":false,\"message\":\"no\"}";
        assertThrows(IOException.class, () -> client("e", "p").fetchToken());
    }

    @Test
    @DisplayName("сервер не отвечает за таймаут → исключение")
    void timeout() {
        delayMs = 2000;
        TokenClient slow = new TokenClient(config("e", "p"), HttpClient.newHttpClient(), new ObjectMapper(),
            Duration.ofMillis(300));

        assertThrows(IOException.class, slow::fetchToken);
    }
}
