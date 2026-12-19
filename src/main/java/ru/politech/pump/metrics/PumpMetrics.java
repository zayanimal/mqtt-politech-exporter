package ru.politech.pump.metrics;

import static ru.politech.pump.constant.PumpMetricDefinitions.METRICS;

import io.prometheus.metrics.core.metrics.Counter;
import io.prometheus.metrics.core.metrics.Gauge;
import lombok.val;
import ru.politech.pump.dto.PumpStatus;

import java.time.Instant;
import java.util.List;

/** Превращает PumpStatus в метрики Prometheus (label: device). */
public class PumpMetrics {

    private final List<Gauge> gauges;

    private final Gauge info = Gauge.builder().name("pump_firmware")
        .help("Информация об устройстве, значение всегда 1")
        .labelNames("device", "type", "fw_ver").register();

    private final Gauge mqttUp = Gauge.builder().name("pump_mqtt_connected")
        .help("1 если MQTT-сессия с брокером установлена").register();

    private final Counter messages = Counter.builder().name("pump_status_messages")
        .help("Принято status-сообщений").labelNames("device").register();

    private final Counter parseErrors = Counter.builder().name("pump_status_parse_errors")
        .help("Ошибки разбора status-сообщений").register();

    private final Counter mqttConnections = Counter.builder().name("pump_mqtt_connections")
        .help("Сколько раз устанавливалась MQTT-сессия (включая первую)").register();

    private final Gauge lastSeen = Gauge.builder().name("pump_last_status_timestamp_seconds")
        .help("Unix-время получения последнего status")
        .labelNames("device").register();


    public PumpMetrics() {
        this.gauges = METRICS.stream()
            .map(d -> Gauge.builder().name(d.name()).help(d.help()).labelNames("device").register())
            .toList();
    }

    public void update(String device, PumpStatus pumpStatus) {
        for (int i = 0; i < METRICS.size(); i++) {
            val status = METRICS.get(i).value().apply(pumpStatus);

            if (status != null) {
                gauges.get(i).labelValues(device).set(status.doubleValue());
            }
        }

        info.labelValues(device, String.valueOf(pumpStatus.type()), pumpStatus.fwVer() == null ? "" : pumpStatus.fwVer()).set(1);
        lastSeen.labelValues(device).set(Instant.now().toEpochMilli() / 1000.0);
        messages.labelValues(device).inc();
    }

    public void mqttConnected() {
        mqttUp.set(1);
        mqttConnections.inc();
    }

    public void mqttDisconnected() {
        mqttUp.set(0);
    }

    public void parseError() {
        parseErrors.inc();
    }
}
