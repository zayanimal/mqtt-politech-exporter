package ru.politech.pump;

import io.prometheus.metrics.exporter.httpserver.HTTPServer;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import ru.politech.pump.di.DaggerAppComponent;

import java.util.concurrent.CountDownLatch;

@Slf4j
public class Main {

    public static void main(String[] args) throws Exception {
        val app = DaggerAppComponent.create(); // граф зависимостей собирает Dagger (см. AppModule)
        val configuration = app.config();

        val http = HTTPServer.builder().port(configuration.metricsPort()).buildAndStart();

        log.info("Метрики: http://localhost:{}/metrics", configuration.metricsPort());

        if (!configuration.tokenRefreshEnabled()) {
            log.info("POLITECH_EXPORTER_AUTH_EMAIL/POLITECH_EXPORTER_AUTH_PASSWORD не заданы: автообновление токена отключено");
        }

        val client = app.statusClient();
        client.start();
        app.watchdog().schedule(app.scheduler()); // watchdog: каждые 5 с

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            client.stop();
            http.stop();
        }));

        // Блокируем главный поток навсегда: HTTP-сервер и MQTT-клиент работают в фоновых
        // потоках, и без этого ожидания main завершился бы, а вместе с ним и JVM.
        // countDown() не вызывается нигде, поэтому выход происходит только по сигналу
        // (SIGTERM / Ctrl+C), когда срабатывает shutdown hook выше.
        new CountDownLatch(1).await();
    }
}
