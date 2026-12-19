package ru.politech.pump.message;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hivemq.client.mqtt.mqtt3.message.publish.Mqtt3Publish;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import ru.politech.pump.dto.PumpStatus;
import ru.politech.pump.metrics.PumpMetrics;
import ru.politech.pump.session.impl.SessionTracker;

import java.nio.charset.StandardCharsets;

/** Разбирает входящие MQTT-сообщения: топик → устройство, JSON → PumpStatus, метрики и учёт активности. */
@Slf4j
@Singleton
@RequiredArgsConstructor(onConstructor_ = @Inject)
public class StatusMessageHandler {

    private final PumpMetrics metrics;

    private final ObjectMapper mapper;

    private final SessionTracker tracker;

    /**
     * Глобальный обработчик всех MQTT publish-сообщений.
     * @param publish сообщение, которое только что пришло от брокера
     */
    public void onPublish(Mqtt3Publish publish) {
        // /dev/<user>/<device>/status/  ->  ["", "dev", user, device, "status"]
        val topic = publish.getTopic().toString();
        val topicParts = topic.split("/");
        if (topicParts.length < 5 || !"status".equals(topicParts[4])) { // проверяем, что это топик статуса
            log.info("Сообщение в другой топик: '{}' ({} байт)", topic, publish.getPayloadAsBytes().length);
            return; // игнорируем — не наш топик
        }
        try {
            val status = mapper.readValue( // парсим JSON в объект PumpStatus
                    new String(publish.getPayloadAsBytes(), StandardCharsets.UTF_8), PumpStatus.class);
            metrics.update(topicParts[3], status); // передаём метрике (topicParts[3] = device)
            val messageCount = tracker.statusReceived(topicParts[3]); // активность и счётчик сессии
            log.info("status #{} {}: давление={} МПа, ток={}, uptime={}", messageCount, topicParts[3],
                    status.currentPressureMpa(), status.currentAmperage(), status.uptime());
        } catch (Exception e) {
            metrics.parseError(); // метрика: ошибка парсинга
            log.warn("Не удалось разобрать status из {}: {}", topic, e.toString());
        }
    }
}
