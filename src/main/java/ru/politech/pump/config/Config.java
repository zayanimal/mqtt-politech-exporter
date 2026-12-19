package ru.politech.pump.config;

/** Настройки из переменных окружения. */
public record Config(

    String host,

    int port,

    String userUuid,      // он же username и часть топика: /dev/<userUuid>/...

    String password,      // JWT из CONNECT

    String trustPemPath,  // PEM с сертификатом брокера (приватный CA), может быть null

    int metricsPort,

    int statusTimeoutSec, // сколько секунд без status считать сессию зависшей

    String device, // uuid устройств, которым нужно отправлять команду freq

    int freqSec,          // период отправки status устройством

    String authUrl,       // URL логина для получения нового токена

    String authEmail,     // email для логина, может быть null

    String authPassword   // пароль для логина, может быть null
) {

    public static Config fromEnv() {
        return new Config(
            required("POLITECH_EXPORTER_MQTT_HOST"),
            Integer.parseInt(env("POLITECH_EXPORTER_MQTT_PORT", "8883")),
            required("POLITECH_EXPORTER_MQTT_USER_UUID"),
            required("POLITECH_EXPORTER_MQTT_PASSWORD"),
            env("POLITECH_EXPORTER_MQTT_TRUST_PEM", "server.pem"),
            Integer.parseInt(env("POLITECH_EXPORTER_METRICS_PORT", "9400")),
            Integer.parseInt(env("POLITECH_EXPORTER_STATUS_TIMEOUT_SEC", "45")),
            required("POLITECH_EXPORTER_MQTT_DEVICES"),
            Integer.parseInt(env("POLITECH_EXPORTER_STATUS_FREQ_SEC", "10")),
            required("POLITECH_EXPORTER_AUTH_URL"),
            env("POLITECH_EXPORTER_AUTH_EMAIL", null),
            env("POLITECH_EXPORTER_AUTH_PASSWORD", null));
    }

    /** Обновление токена включено, только если заданы и email, и пароль. */
    public boolean tokenRefreshEnabled() {
        return authEmail != null && authPassword != null;
    }

    /** Подписка только на status всех устройств пользователя. */
    public String statusTopicFilter() {
        return "/dev/" + userUuid + "/+/status/#";
    }

    private static String env(String k, String def) {
        String v = System.getenv(k);
        return (v == null || v.isBlank()) ? def : v;
    }

    private static String required(String k) {
        String v = env(k, null);
        if (v == null) {
            throw new IllegalStateException("Не задана переменная окружения " + k);
        }
        return v;
    }
}
