package ru.politech.pump.session.impl;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import com.hivemq.client.mqtt.MqttClientState;
import com.hivemq.client.mqtt.datatypes.MqttQos;
import com.hivemq.client.mqtt.lifecycle.MqttClientDisconnectedContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import ru.politech.pump.config.Config;
import ru.politech.pump.metrics.PumpMetrics;
import ru.politech.pump.mqtt.impl.AuthFailureDetector;
import ru.politech.pump.mqtt.MqttClientFactory;
import ru.politech.pump.mqtt.SessionListener;
import ru.politech.pump.message.FreqCommandSender;
import ru.politech.pump.message.StatusMessageHandler;
import ru.politech.pump.reconnect.ReconnectPolicy;
import ru.politech.pump.session.SessionHealth;
import ru.politech.pump.token.TokenProvider;

import java.util.UUID;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Оркестратор MQTT-сессии, подписанной только на /dev/{user}/+/status/#.
 *
 * Сессия поддерживается так:
 *  1. keepalive 15 с — клиент сам обнаруживает мёртвый TCP;
 *  2. при любом разрыве или неудачном connect строится НОВЫЙ клиент с новым clientId
 *     (как делает приложение: <userUuid>_<random uuid>) и через 1..30 с подключается, бесконечно;
 *  3. watchdog ({@link Watchdog}): если клиент завис в DISCONNECTED, либо соединение есть, но status не приходит
 *     дольше statusTimeoutSec — принудительно переподключаемся; молчащему устройству повторяем freq.
 *
 * Всё остальное (создание клиента, токен, backoff, разбор status, freq, статистика) делегируется компонентам.
 */
@Slf4j
@Singleton
@RequiredArgsConstructor(onConstructor_ = @Inject)
public class StatusClient implements SessionListener, SessionHealth {

    private final PumpMetrics metrics;

    /** Активный MQTT-клиент (меняется при реконнекте). */
    private final ClientHolder client;

    private final Config configuration;

    private final TokenProvider tokens;

    private final SessionTracker tracker;

    /** clientId актуального клиента — по нему отбрасываем события устаревших клиентов. */
    private volatile String currentClientId;

    /** Флаг остановки приложения. */
    private volatile boolean stopping = false;

    private final FreqCommandSender freqSender;

    private final StatusMessageHandler messages;

    private final MqttClientFactory clientFactory;

    private final ReconnectPolicy reconnectPolicy;

    /** Планировщик отложенных реконнектов (общий с watchdog). */
    private final ScheduledExecutorService scheduler;

    /** Флаг: запланирован ли реконнект (только один одновременно). */
    private final AtomicBoolean reconnectScheduled = new AtomicBoolean(false);

    /**
     * Запуск клиента.
     * Создаёт новый клиент и подключает его.
     */
    public void start() {
        connectNew();
    }

    /**
     * Остановка клиента.
     */
    public void stop() {
        stopping = true; // флаг остановки
        scheduler.shutdownNow(); // прерываем watchdog-цикл и отложенные реконнекты
        try {
            client.get().disconnect().get(5, TimeUnit.SECONDS); // ждём завершения отключения
        } catch (Exception e) {
            log.warn("Ошибка при отключении: {}", e.toString());
        }
    }

    /**
     * Создаёт свежий клиент (новый clientId) и подключает его.
     */
    private void connectNew() {
        val clientId = configuration.userUuid() + "_" + UUID.randomUUID(); // clientId: <userUuid>_<random uuid>
        currentClientId = clientId;
        val created = clientFactory.create(clientId, this, messages::onPublish);
        client.set(created);
        clientFactory.connect(created, tokens.currentToken());
    }

    /**
     * Обработчик события подключения.
     * @param clientId идентификатор клиента, который только что подключился (может быть устаревшим)
     */
    @Override
    public void onConnected(String clientId) {
        if (!clientId.equals(currentClientId)) { // событие от устаревшего клиента — игнорируем
            return;
        }
        val connectedClient = client.get();
        reconnectPolicy.reset(); // сброс счётчика попыток реконнекта
        tracker.sessionStarted(); // сброс счётчика сообщений, время подключения и активности
        metrics.mqttConnected(); // обновляем метрику
        log.info("MQTT подключён к {}:{}", configuration.host(), configuration.port());

        // Подписываемся на топик статуса
        connectedClient.subscribeWith()
            .topicFilter(configuration.statusTopicFilter()) // фильтр: /dev/{user}/+/status/#
            .qos(MqttQos.AT_LEAST_ONCE) // QoS 1 — минимум одна доставка
            .send()
            .whenComplete((ack, err) -> { // обработка результата подписки
                if (err != null) {
                    log.error("Ошибка подписки: {} — переподключаюсь", err.toString());
                    connectedClient.disconnect(); // отключаем при ошибке подписки — сработает onDisconnected
                } else {
                    log.info("Подписан на {}, ответ брокера: {}", configuration.statusTopicFilter(), ack.getReturnCodes());
                    freqSender.send(configuration.device()); // отправляем команду freq устройству
                }
            });
    }

    /**
     * Обработчик события отключения.
     * @param clientId идентификатор клиента, который отключился
     * @param ctx контекст события (причина и источник)
     */
    @Override
    public void onDisconnected(String clientId, MqttClientDisconnectedContext ctx) {
        if (!clientId.equals(currentClientId)) { // событие от устаревшего клиента — игнорируем
            return;
        }
        metrics.mqttDisconnected(); // обновляем метрику
        val wasConnected = tracker.sessionEnded(); // false — разрыв произошёл на этапе CONNECT
        if (stopping) { // если остановка запущена — не реконнектимся
            return;
        }
        log.warn("MQTT отключён ({}): {}", ctx.getSource(), ctx.getCause().toString());
        if (AuthFailureDetector.isAuthRejected(ctx.getCause(), wasConnected)) {
            tokens.markAuthRejected();
        }
        scheduleReconnect(); // планируем реконнект
    }

    /**
     * Планирует переподключение через 1..30 секунд.
     * Через 1..30с выбрасывает старый клиент и подключает новый.
     * Одновременно — только один запланированный реконнект (AtomicBoolean).
     */
    private void scheduleReconnect() {
        if (stopping || !reconnectScheduled.compareAndSet(false, true)) { // только один реконнект одновременно
            return;
        }
        val delay = reconnectPolicy.nextDelaySec(); // экспоненциальная задержка: 1,2,4,8,16,30,30...
        log.info("Переподключение через {} с (попытка {})", delay, reconnectPolicy.attempts());
        scheduler.schedule(() -> { // запускаем задачу в планировщике
            try {
                val oldClient = client.get(); // запоминаем старый клиент
                reconnectScheduled.set(false); // сбрасываем флаг (разрешаем новый реконнект)
                if (oldClient != null) { // отключаем старый клиент (для уже разорванного — просто завершится с ошибкой)
                    oldClient.disconnect();
                }
                tokens.refreshIfNeeded(); // при отказе авторизации — новый токен до создания клиента
                connectNew(); // создаём и подключаем новый клиент
            } catch (Exception e) {
                log.error("Ошибка при переподключении: {}", e.toString());
                scheduleReconnect(); // пробуем снова (рекурсия)
            }
        }, delay, TimeUnit.SECONDS);
    }

    @Override
    public MqttClientState state() {
        return client.get().getState();
    }

    @Override
    public boolean hasReconnectScheduled() {
        return reconnectScheduled.get();
    }

    @Override
    public void requestReconnect() {
        scheduleReconnect();
    }

    @Override
    public void forceDisconnect() {
        client.get().disconnect();
    }
}
