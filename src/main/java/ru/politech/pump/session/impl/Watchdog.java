package ru.politech.pump.session.impl;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import com.hivemq.client.mqtt.MqttClientState;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import ru.politech.pump.config.Config;
import ru.politech.pump.message.FreqCommandSender;
import ru.politech.pump.session.SessionHealth;

import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * Watchdog-цикл (запускается каждые 5 с).
 * Страховка поверх обработчика разрывов:
 *  - если клиент в DISCONNECTED без запланированного реконнекта — запускаем реконнект;
 *  - если клиент CONNECTED, но статус не приходит дольше statusTimeoutSec — отключаем (перезапуск);
 *  - если устройство молчит дольше 3×freq — отправляем команду freq.
 */
@Slf4j
@Singleton
@RequiredArgsConstructor(onConstructor_ = @Inject)
public class Watchdog {

    private static final long PERIOD_SEC = 5;

    private final LongSupplier clock;

    private final Config configuration;

    private final SessionHealth session;

    private final SessionTracker tracker;

    private final FreqCommandSender freqSender;

    /** Запускает проверку каждые 5 с на переданном планировщике. */
    public void schedule(ScheduledExecutorService scheduler) {
        scheduler.scheduleWithFixedDelay(this::check, PERIOD_SEC, PERIOD_SEC, TimeUnit.SECONDS);
    }

    /** Один проход проверки. */
    public void check() {
        try {
            val state = session.state(); // состояние клиента (CONNECTED/DISCONNECTED)
            val nowMs = clock.getAsLong();
            val silentMs = nowMs - tracker.lastActivityMs(); // время с последней активности

            if (state == MqttClientState.DISCONNECTED) {
                // Клиент отключён — проверяем, не запланирован ли уже реконнект
                if (!session.hasReconnectScheduled()) {
                    log.warn("watchdog: клиент в DISCONNECTED без запланированного реконнекта");
                    session.requestReconnect();
                }
            } else if (state == MqttClientState.CONNECTED) {
                // Клиент подключён — проверяем, не молчит ли устройство
                if (silentMs > configuration.statusTimeoutSec() * 1000L) {
                    log.warn("watchdog: {} с без status при живом соединении — переподключаюсь", silentMs / 1000);
                    tracker.touch(); // обновляем активность (чтобы не спамить)
                    session.forceDisconnect(); // дальше сработает onDisconnected -> scheduleReconnect
                } else {
                    // Устройство молчит — повторяем команду freq (как это делает приложение)
                    val device = configuration.device();
                    if (nowMs - tracker.lastSeenMs(device) > 3L * configuration.freqSec() * 1000) {
                        freqSender.send(device);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("watchdog: {}", e.toString()); // логим ошибку watchdog (не критично)
        }
    }
}
