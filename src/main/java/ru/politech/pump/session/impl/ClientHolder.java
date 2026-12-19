package ru.politech.pump.session.impl;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import lombok.NoArgsConstructor;

import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient;

import java.util.function.Supplier;

/** Ссылка на актуальный MQTT-клиент (меняется при реконнекте); общая для оркестратора и отправителя freq. */
@Singleton
@NoArgsConstructor(onConstructor_ = @Inject)
public class ClientHolder implements Supplier<Mqtt3AsyncClient> {

    private volatile Mqtt3AsyncClient client;

    @Override
    public Mqtt3AsyncClient get() {
        return client;
    }

    public void set(Mqtt3AsyncClient client) {
        this.client = client;
    }
}
