package ru.politech.pump.session;

import com.hivemq.client.mqtt.MqttClientState;

/** Узкий интерфейс сессии для watchdog: состояние и принудительное восстановление. */
public interface SessionHealth {

    /** Состояние актуального MQTT-клиента. */
    MqttClientState state();

    /** Запланирован ли уже реконнект. */
    boolean hasReconnectScheduled();

    /** Планирует реконнект (если он ещё не запланирован). */
    void requestReconnect();

    /** Принудительно отключает актуального клиента — дальше сработает обычный путь реконнекта. */
    void forceDisconnect();
}
