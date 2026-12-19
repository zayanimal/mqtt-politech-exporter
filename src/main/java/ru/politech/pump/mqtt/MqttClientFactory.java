package ru.politech.pump.mqtt;

import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient;
import com.hivemq.client.mqtt.mqtt3.message.publish.Mqtt3Publish;

import java.util.function.Consumer;

/** Граница с MQTT-библиотекой: создание и подключение клиента. */
public interface MqttClientFactory {

    /**
     * Создаёт (но не подключает) клиент.
     * @param clientId идентификатор клиента
     * @param listener получатель событий подключения/отключения
     * @param publishHandler глобальный обработчик всех входящих publish-сообщений
     */
    Mqtt3AsyncClient create(String clientId, SessionListener listener, Consumer<Mqtt3Publish> publishHandler);

    /**
     * Подключает клиента: keepAlive=15с, чистая сессия, авторизация по userUuid/токену.
     * @param token значение password в CONNECT
     */
    void connect(Mqtt3AsyncClient client, String token);
}
