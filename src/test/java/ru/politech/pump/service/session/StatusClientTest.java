package ru.politech.pump.service.session;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hivemq.client.mqtt.MqttClientState;
import com.hivemq.client.mqtt.lifecycle.MqttClientDisconnectedContext;
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient;
import com.hivemq.client.mqtt.mqtt3.exceptions.Mqtt3ConnAckException;
import com.hivemq.client.mqtt.mqtt3.message.connect.connack.Mqtt3ConnAckReturnCode;
import com.hivemq.client.mqtt.mqtt3.message.publish.Mqtt3Publish;
import lombok.val;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ru.politech.pump.config.Config;
import ru.politech.pump.metrics.PumpMetrics;
import ru.politech.pump.mqtt.MqttClientFactory;
import ru.politech.pump.mqtt.SessionListener;
import ru.politech.pump.message.FreqCommandSender;
import ru.politech.pump.message.StatusMessageHandler;
import ru.politech.pump.reconnect.impl.ExponentialBackoffPolicy;
import ru.politech.pump.session.impl.ClientHolder;
import ru.politech.pump.session.impl.SessionTracker;
import ru.politech.pump.session.impl.StatusClient;
import ru.politech.pump.token.impl.RefreshingTokenProvider;
import ru.politech.pump.token.impl.StaticTokenProvider;
import ru.politech.pump.token.impl.TokenClient;
import ru.politech.pump.token.TokenProvider;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Тесты оркестратора StatusClient без брокера, сети и spy.
 * <p>
 *  - MQTT-клиенты — мок-объекты, которые выдаёт {@link FakeClientFactory} (и запоминает вызовы connect);
 *  - планировщик — мок: тест проверяет задержку и сам запускает пойманную задачу;
 *  - время — {@code now}; токен — настоящий {@link RefreshingTokenProvider} поверх мока {@link TokenClient}.
 */
@ExtendWith(MockitoExtension.class)
class StatusClientTest {

    private static final String USER = "user1";

    private static final Config CONFIG = new Config("localhost", 8883, USER, "pw", null, 9400, 45, "d1", 10,
        "http://localhost/login", null, null);

    /** Фабрика клиентов для тестов: выдаёт моки, запоминает clientId и токен каждого connect. */
    static class FakeClientFactory implements MqttClientFactory {
        final List<Mqtt3AsyncClient> clients = new ArrayList<>();
        final List<String> ids = new ArrayList<>();
        final List<String> tokens = new ArrayList<>();
        Consumer<Mqtt3Publish> lastPublishHandler;
        SessionListener lastListener;

        @Override
        public Mqtt3AsyncClient create(String clientId, SessionListener listener, Consumer<Mqtt3Publish> publishHandler) {
            val client = mock(Mqtt3AsyncClient.class, RETURNS_DEEP_STUBS);
            clients.add(client);
            ids.add(clientId);
            lastListener = listener;
            lastPublishHandler = publishHandler;
            return client;
        }

        @Override
        public void connect(Mqtt3AsyncClient client, String token) {
            assertSame(clients.get(clients.size() - 1), client);
            tokens.add(token);
        }

        Mqtt3AsyncClient lastClient() {
            return clients.get(clients.size() - 1);
        }

        String lastId() {
            return ids.get(ids.size() - 1);
        }
    }

    @Mock
    PumpMetrics metrics;

    @Mock
    MqttClientDisconnectedContext disconnectCtx;

    @Mock
    ScheduledExecutorService scheduler;

    @Mock
    TokenClient tokenClient;

    FakeClientFactory factory = new FakeClientFactory();

    AtomicLong now = new AtomicLong(1_000_000);

    StatusClient statusClient;

    @BeforeEach
    void setUp() {
        statusClient = createClient(new RefreshingTokenProvider(CONFIG, tokenClient));
        lenient().when(disconnectCtx.getCause()).thenReturn(new RuntimeException("тестовый разрыв"));
    }

    private StatusClient createClient(TokenProvider tokens) {
        val config = CONFIG;
        val tracker = new SessionTracker(now::get);
        val holder = new ClientHolder();
        return new StatusClient(metrics, holder, config, tokens, tracker,
            new FreqCommandSender(config, tracker, holder),
            new StatusMessageHandler(metrics, new ObjectMapper(), tracker),
            factory, new ExponentialBackoffPolicy(), scheduler);
    }

    private Runnable capturedReconnectTask() {
        val task = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).schedule(task.capture(), anyLong(), any());
        return task.getValue();
    }

    @Nested
    @DisplayName("start: первое подключение")
    class Start {

        @Test
        @DisplayName("создаёт клиента с clientId <user>_<uuid> и подключает его текущим токеном")
        void connectsWithCurrentToken() {
            statusClient.start();

            assertEquals(1, factory.clients.size());
            assertTrue(factory.lastId().startsWith(USER + "_"));
            assertEquals("pw", factory.tokens.get(0));
        }
    }

    @Nested
    @DisplayName("onConnected: что делаем после подключения")
    class OnConnected {

        @Test
        @DisplayName("актуальный клиент → метрика «подключён» и подписка")
        void currentClientMarksMetricsConnected() {
            statusClient.start();

            statusClient.onConnected(factory.lastId());

            verify(metrics).mqttConnected();
            verify(factory.lastClient()).subscribeWith();
        }

        @Test
        @DisplayName("устаревший клиент → игнорируется")
        void staleClientIsIgnored() {
            statusClient.start();

            statusClient.onConnected("user1_old");

            verifyNoInteractions(metrics);
        }
    }

    /**
     * При каждом реконнекте создаётся НОВЫЙ клиент с новым clientId, а старый может ещё
     * присылать события. Обработчик сравнивает clientId события с актуальным и отбрасывает чужие.
     */
    @Nested
    @DisplayName("onDisconnected: события актуального и устаревшего клиента")
    class OnDisconnected {

        @Test
        @DisplayName("событие устаревшего клиента → полностью игнорируется")
        void staleClientIsIgnored() {
            statusClient.start();

            statusClient.onDisconnected("user1_old", disconnectCtx);

            verifyNoInteractions(metrics);
            verify(scheduler, never()).schedule(any(Runnable.class), anyLong(), any());
        }

        @Test
        @DisplayName("актуальный клиент → метрика «отключён» и запланирован реконнект")
        void currentClientSchedulesReconnect() {
            statusClient.start();

            statusClient.onDisconnected(factory.lastId(), disconnectCtx);

            verify(metrics).mqttDisconnected();
            verify(scheduler).schedule(any(Runnable.class), eq(1L), eq(TimeUnit.SECONDS));
        }

        @Test
        @DisplayName("приложение останавливается → реконнект не планируем")
        void noReconnectWhenStopping() {
            statusClient.start();
            statusClient.stop();

            statusClient.onDisconnected(factory.lastId(), disconnectCtx);

            verify(metrics).mqttDisconnected();
            verify(scheduler, never()).schedule(any(Runnable.class), anyLong(), any());
        }
    }

    @Nested
    @DisplayName("реконнект: задержка и одиночность")
    class Reconnect {

        private final ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);

        /** Разрыв актуального клиента, проверка задержки и «отработка» задачи планировщика. */
        private void disconnectAndExpectDelay(long expectedSec) {
            statusClient.onDisconnected(factory.lastId(), disconnectCtx);
            verify(scheduler).schedule(task.capture(), eq(expectedSec), eq(TimeUnit.SECONDS));
            task.getValue().run(); // вместо ожидания expectedSec секунд
            clearInvocations(scheduler);
        }

        @Test
        @DisplayName("задержка растёт 1,2,4,8,16,30,30 с")
        void exponentialBackoff() {
            statusClient.start();

            for (long expected : new long[] {1, 2, 4, 8, 16, 30, 30}) {
                disconnectAndExpectDelay(expected);
            }
        }

        @Test
        @DisplayName("успешное подключение сбрасывает задержку обратно к 1 с")
        void successfulConnectResetsBackoff() {
            statusClient.start();
            disconnectAndExpectDelay(1);
            disconnectAndExpectDelay(2);

            statusClient.onConnected(factory.lastId());

            disconnectAndExpectDelay(1);
        }

        @Test
        @DisplayName("пока реконнект запланирован, второй не создаётся")
        void onlyOneReconnectAtATime() {
            statusClient.start();
            val id = factory.lastId();

            statusClient.onDisconnected(id, disconnectCtx);
            statusClient.onDisconnected(id, disconnectCtx);

            verify(scheduler, times(1)).schedule(any(Runnable.class), anyLong(), any());
        }

        @Test
        @DisplayName("задача реконнекта отключает старого клиента и создаёт нового с новым clientId")
        void taskReplacesClient() {
            statusClient.start();
            val oldClient = factory.lastClient();
            val oldId = factory.lastId();
            statusClient.onDisconnected(oldId, disconnectCtx);

            capturedReconnectTask().run();

            verify(oldClient).disconnect();
            assertEquals(2, factory.clients.size());
            assertNotEquals(oldId, factory.lastId());
            assertEquals(2, factory.tokens.size());
            // события старого клиента после замены игнорируются
            clearInvocations(scheduler, metrics);
            statusClient.onDisconnected(oldId, disconnectCtx);
            verifyNoInteractions(metrics);
        }
    }

    /** Обновление токена при отказе авторизации: флаг ставится в onDisconnected, токен берётся перед новым клиентом. */
    @Nested
    @DisplayName("токен: обновление при отказе авторизации")
    class TokenRefresh {

        private MqttClientDisconnectedContext rejected(Mqtt3ConnAckReturnCode code) {
            val cause = mock(Mqtt3ConnAckException.class, RETURNS_DEEP_STUBS);
            when(cause.getMqttMessage().getReturnCode()).thenReturn(code);
            val ctx = mock(MqttClientDisconnectedContext.class);
            when(ctx.getCause()).thenReturn(cause);
            return ctx;
        }

        private void disconnectAndRunReconnect(MqttClientDisconnectedContext ctx) {
            statusClient.onDisconnected(factory.lastId(), ctx);
            capturedReconnectTask().run();
            clearInvocations(scheduler);
        }

        @Test
        @DisplayName("NOT_AUTHORIZED → запрос токена и подключение с новым токеном")
        void rejectionRefreshesToken() throws Exception {
            when(tokenClient.fetchToken()).thenReturn("new-token");
            statusClient.start();

            disconnectAndRunReconnect(rejected(Mqtt3ConnAckReturnCode.NOT_AUTHORIZED));

            verify(tokenClient).fetchToken();
            assertEquals(List.of("pw", "new-token"), factory.tokens);
        }

        @Test
        @DisplayName("ошибка запроса токена → реконнект с прежним токеном, следующий отказ повторяет запрос")
        void fetchFailureKeepsOldTokenAndRetries() throws Exception {
            when(tokenClient.fetchToken()).thenThrow(new IOException("auth down")).thenReturn("new-token");
            statusClient.start();
            val ctx = rejected(Mqtt3ConnAckReturnCode.NOT_AUTHORIZED);

            disconnectAndRunReconnect(ctx);
            assertEquals(List.of("pw", "pw"), factory.tokens);

            disconnectAndRunReconnect(ctx);
            assertEquals(List.of("pw", "pw", "new-token"), factory.tokens);
            verify(tokenClient, times(2)).fetchToken();
        }

        @Test
        @DisplayName("обновление не настроено → токен не запрашивается, реконнект идёт как обычно")
        void notConfiguredDoesNotFetch() {
            statusClient = createClient(new StaticTokenProvider(CONFIG));
            statusClient.start();

            disconnectAndRunReconnect(rejected(Mqtt3ConnAckReturnCode.NOT_AUTHORIZED));

            assertEquals(List.of("pw", "pw"), factory.tokens);
            verifyNoInteractions(tokenClient);
        }

        @Test
        @DisplayName("иная причина разрыва → запрос токена не выполняется")
        void otherCauseDoesNotFetch() throws Exception {
            statusClient.start();

            disconnectAndRunReconnect(disconnectCtx);
            disconnectAndRunReconnect(rejected(Mqtt3ConnAckReturnCode.SERVER_UNAVAILABLE));

            verify(tokenClient, never()).fetchToken();
        }
    }

    @Nested
    @DisplayName("stop и SessionHealth")
    class StopAndHealth {

        @Test
        @DisplayName("stop отключает актуального клиента и останавливает планировщик")
        void stopDisconnectsClient() throws Exception {
            statusClient.start();

            statusClient.stop();

            verify(scheduler).shutdownNow();
            verify(factory.lastClient().disconnect()).get(5, TimeUnit.SECONDS);
        }

        @Test
        @DisplayName("SessionHealth: состояние клиента, реконнект и принудительное отключение")
        void sessionHealthDelegates() {
            statusClient.start();
            when(factory.lastClient().getState()).thenReturn(MqttClientState.CONNECTED);

            assertEquals(MqttClientState.CONNECTED, statusClient.state());
            assertFalse(statusClient.hasReconnectScheduled());

            statusClient.requestReconnect();
            assertTrue(statusClient.hasReconnectScheduled());
            verify(scheduler).schedule(any(Runnable.class), eq(1L), eq(TimeUnit.SECONDS));

            statusClient.forceDisconnect();
            verify(factory.lastClient()).disconnect();
        }
    }
}
