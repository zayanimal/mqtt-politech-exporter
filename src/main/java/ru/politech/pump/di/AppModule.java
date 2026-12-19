package ru.politech.pump.di;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient;
import dagger.Binds;
import dagger.Module;
import dagger.Provides;
import jakarta.inject.Named;
import jakarta.inject.Provider;
import jakarta.inject.Singleton;
import lombok.val;
import ru.politech.pump.config.Config;
import ru.politech.pump.metrics.PumpMetrics;
import ru.politech.pump.mqtt.impl.HiveMqClientFactory;
import ru.politech.pump.mqtt.MqttClientFactory;
import ru.politech.pump.mqtt.impl.TlsTrustFactory;
import ru.politech.pump.reconnect.impl.ExponentialBackoffPolicy;
import ru.politech.pump.reconnect.ReconnectPolicy;
import ru.politech.pump.session.impl.ClientHolder;
import ru.politech.pump.session.SessionHealth;
import ru.politech.pump.session.impl.StatusClient;
import ru.politech.pump.token.impl.RefreshingTokenProvider;
import ru.politech.pump.token.impl.StaticTokenProvider;
import ru.politech.pump.token.TokenProvider;

import javax.net.ssl.TrustManagerFactory;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/** Связывание зависимостей приложения (composition root). Единственное место, где выбираются реализации. */
@Module
public interface AppModule {

    @Binds
    ReconnectPolicy reconnectPolicy(ExponentialBackoffPolicy policy);

    @Binds
    MqttClientFactory mqttClientFactory(HiveMqClientFactory factory);

    @Binds
    SessionHealth sessionHealth(StatusClient client);

    @Binds
    Supplier<Mqtt3AsyncClient> activeClient(ClientHolder holder);

    @Provides
    @Singleton
    static Config config() {
        return Config.fromEnv();
    }

    @Provides
    @Singleton
    static PumpMetrics metrics() {
        return new PumpMetrics();
    }

    @Provides
    @Singleton
    static ObjectMapper objectMapper() {
        return new ObjectMapper();
    }

    @Provides
    static LongSupplier clock() {
        return System::currentTimeMillis;
    }

    @Provides
    @Singleton
    static ScheduledExecutorService scheduler() {
        return Executors.newSingleThreadScheduledExecutor(r -> {
            val t = new Thread(r, "mqtt-watchdog");
            t.setDaemon(true); // не блокирует JVM при завершении приложения
            return t;
        });
    }

    @Provides
    @Singleton
    static HttpClient httpClient() {
        return HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    }

    @Provides
    @Named("tokenRequestTimeout")
    static Duration tokenRequestTimeout() {
        return Duration.ofSeconds(10);
    }

    /** С POLITECH_EXPORTER_AUTH_EMAIL/POLITECH_EXPORTER_AUTH_PASSWORD токен обновляется после отказа авторизации, иначе остаётся постоянным. */
    @Provides
    @Singleton
    static TokenProvider tokenProvider(Config configuration, Provider<RefreshingTokenProvider> refreshing,
                                       Provider<StaticTokenProvider> fixed) {
        return configuration.tokenRefreshEnabled() ? refreshing.get() : fixed.get();
    }

    @Provides
    @Singleton
    static Optional<TrustManagerFactory> trustManagerFactory(Config configuration) {
        if (configuration.trustPemPath() == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(TlsTrustFactory.fromPem(configuration.trustPemPath()));
        } catch (Exception e) {
            throw new IllegalStateException("Не удалось загрузить сертификаты из " + configuration.trustPemPath(), e);
        }
    }
}
