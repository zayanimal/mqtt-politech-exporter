package ru.politech.pump.mqtt;

import com.hivemq.client.mqtt.lifecycle.MqttClientDisconnectedContext;

/** События жизненного цикла MQTT-клиента; clientId позволяет отличать события устаревших клиентов. */
public interface SessionListener {

    /** @param clientId идентификатор клиента, который только что подключился */
    void onConnected(String clientId);

    /**
     * @param clientId идентификатор клиента, который отключился
     * @param ctx контекст события (причина и источник)
     */
    void onDisconnected(String clientId, MqttClientDisconnectedContext ctx);
}
