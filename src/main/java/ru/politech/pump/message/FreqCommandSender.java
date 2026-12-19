package ru.politech.pump.message;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import com.hivemq.client.mqtt.datatypes.MqttQos;
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ru.politech.pump.config.Config;
import ru.politech.pump.session.impl.SessionTracker;

import java.nio.charset.StandardCharsets;
import java.util.function.Supplier;

/**
 * Отправляет устройству команду freq — ту же, что шлёт приложение:
 * просит устройство слать status каждые freq секунд.
 */
@Slf4j
@Singleton
@RequiredArgsConstructor(onConstructor_ = @Inject)
public class FreqCommandSender {

    private final Config configuration;

    private final SessionTracker tracker;

    private final Supplier<Mqtt3AsyncClient> client;

    /**
     * @param device номер устройства (например "0")
     */
    public void send(String device) {
        tracker.freqSent(device); // запоминаем время отправки
        String payload = "{\"cmd_type\":8,\"num\":18,\"freq\":" + configuration.freqSec() + ",\"req_num\":0}"; // JSON-команда
        String topic = "/dev/" + configuration.userUuid() + "/" + device + "/in/freq/0"; // топик команды
        client.get().publishWith() // асинхронная публикация
                .topic(topic)
                .qos(MqttQos.AT_LEAST_ONCE) // QoS 1 — минимум одна доставка
                .payload(payload.getBytes(StandardCharsets.UTF_8)) // payload в байтах (UTF-8)
                .send()
                .whenComplete((r, e) -> { // обработка результата асинхронно
                    if (e != null) {
                        log.warn("Не удалось отправить freq устройству {}: {}", device, e.toString());
                    } else {
                        log.info("Отправлено в топик '{}': {}", topic, payload);
                    }
                });
    }
}
