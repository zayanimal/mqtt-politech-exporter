package ru.politech.pump.mqtt.impl;

import com.hivemq.client.mqtt.MqttClient;
import com.hivemq.client.mqtt.MqttGlobalPublishFilter;
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient;
import com.hivemq.client.mqtt.mqtt3.message.publish.Mqtt3Publish;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import ru.politech.pump.config.Config;
import ru.politech.pump.mqtt.MqttClientFactory;
import ru.politech.pump.mqtt.SessionListener;

import javax.net.ssl.TrustManagerFactory;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.function.Consumer;

/** Единственное место, знающее про HiveMQ builder: MQTT 3.1.1, SSL, обработчики событий. */
@Slf4j
@Singleton
@RequiredArgsConstructor(onConstructor_ = @Inject)
public class HiveMqClientFactory implements MqttClientFactory {

    private final Config configuration;

    /** TrustManagerFactory для SSL; пусто — SSL с настройками по умолчанию. */
    private final Optional<TrustManagerFactory> trust;

    @Override
    public Mqtt3AsyncClient create(String clientId, SessionListener listener, Consumer<Mqtt3Publish> publishHandler) {
        val builder = MqttClient.builder()
            .useMqttVersion3() // используем MQTT 3.1.1 (HiveMQ)
            .identifier(clientId)
            .serverHost(configuration.host())
            .serverPort(configuration.port())
            .addConnectedListener(ctx -> listener.onConnected(clientId)) // событие подключения
            .addDisconnectedListener(ctx -> listener.onDisconnected(clientId, ctx)); // событие отключения

        // SSL-конфиг: либо дефолтный, либо с нашим TrustManagerFactory
        val built = (trust.isPresent()
                ? builder.sslConfig().trustManagerFactory(trust.get()).applySslConfig()
                : builder.sslWithDefaultConfig())
            .buildAsync();

        built.publishes(MqttGlobalPublishFilter.ALL, publishHandler::accept); // глобальный обработчик всех publish
        return built;
    }

    @Override
    public void connect(Mqtt3AsyncClient client, String token) {
        client.connectWith()
            .keepAlive(15) // keepalive 15 секунд — клиент сам обнаруживает мёртвый TCP
            .cleanSession(true) // чистая сессия — при реконнекте не получаем старые подписки
            .simpleAuth()
                .username(configuration.userUuid()) // username = userUuid
                .password(token.getBytes(StandardCharsets.UTF_8)) // текущий токен в байтах (UTF-8)
                .applySimpleAuth()
            .send() // отправляем запрос на подключение
            .whenComplete((ack, err) -> { // обработка результата асинхронно
                if (err != null) {
                    log.error("Подключение не удалось: {}", err.toString());
                }
            });
    }
}
