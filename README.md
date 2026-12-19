# mqtt-politech-exporter

MQTT (топик `/dev/<user>/+/status/#`) -> Prometheus `/metrics` -> Grafana. Клиент: HiveMQ MQTT Client.

    mvn -q package
    cp .env.example .env          # заполнить обязательные переменные
    set -a; . ./.env; set +a      # загрузить переменные в окружение
    java -jar target/mqtt-politech-exporter-1.0.0.jar
    curl localhost:9400/metrics | grep ^pump_

prometheus.yml:

    scrape_configs:
      - job_name: pump
        scrape_interval: 15s
        static_configs:
          - targets: ['localhost:9400']

## Настройка
Все параметры задаются переменными окружения с префиксом `POLITECH_EXPORTER_` (чтобы не конфликтовать с другими
приложениями на сервере). Полный список с описанием и значениями по умолчанию — в [`.env.example`](.env);
реальный `.env` лежит в `.gitignore` и `.dockerignore`. Обязательны `MQTT_HOST`, `MQTT_USER_UUID`, `MQTT_PASSWORD`, `MQTT_DEVICES` и `AUTH_URL` (с префиксом): значений по умолчанию для них в репозитории нет.

| Переменная | По умолчанию | Описание |
|---|---|---|
| `POLITECH_EXPORTER_MQTT_HOST` | — (обязательна) | хост брокера |
| `POLITECH_EXPORTER_MQTT_PORT` | `8883` | порт брокера (TLS) |
| `POLITECH_EXPORTER_MQTT_USER_UUID` | — (обязательна) | username и часть топика `/dev/<uuid>/...` |
| `POLITECH_EXPORTER_MQTT_PASSWORD` | — (обязательна) | JWT из CONNECT, **секрет** |
| `POLITECH_EXPORTER_MQTT_TRUST_PEM` | `server.pem` (в Docker `/app/server.pem`) | PEM с сертификатом брокера |
| `POLITECH_EXPORTER_MQTT_DEVICES` | — (обязательна) | uuid устройств через запятую, которым отправляется команда freq |
| `POLITECH_EXPORTER_METRICS_PORT` | `9400` | порт HTTP `/metrics` |
| `POLITECH_EXPORTER_STATUS_TIMEOUT_SEC` | `45` | секунд без status до признания сессии зависшей |
| `POLITECH_EXPORTER_STATUS_FREQ_SEC` | `10` | период отправки status устройством |
| `POLITECH_EXPORTER_AUTH_URL` | — (обязательна) | URL логина для получения нового токена |
| `POLITECH_EXPORTER_AUTH_EMAIL` | — | email для автообновления токена, **секрет** |
| `POLITECH_EXPORTER_AUTH_PASSWORD` | — | пароль для автообновления токена, **секрет** |

## Docker
Образ только упаковывает готовый jar: сначала нужно собрать проект (на хосте нужны JDK 25 и Maven), затем образ:

    mvn clean package
    docker build -t mqtt-politech-exporter .
    docker run -d --name mqtt-politech-exporter -p 9400:9400 \
      --env-file .env \
      mqtt-politech-exporter
    curl localhost:9400/metrics | grep ^pump_

Секреты (`POLITECH_EXPORTER_MQTT_PASSWORD`, `POLITECH_EXPORTER_AUTH_EMAIL`, `POLITECH_EXPORTER_AUTH_PASSWORD`) передаются только через `--env-file .env` или `-e`, в образ они не попадают.
Процесс запускается от пользователя `app` (uid 10001).

Сертификат брокера встроен в образ как `/app/server.pem` (`POLITECH_EXPORTER_MQTT_TRUST_PEM` по умолчанию). Чтобы подменить его:

    docker run ... -v $PWD/my.pem:/certs/my.pem:ro -e POLITECH_EXPORTER_MQTT_TRUST_PEM=/certs/my.pem mqtt-politech-exporter

## Обновление токена
Если брокер отклоняет CONNECT (`BAD_USER_NAME_OR_PASSWORD` / `NOT_AUTHORIZED`), а заданы `POLITECH_EXPORTER_AUTH_EMAIL` и `POLITECH_EXPORTER_AUTH_PASSWORD`,
перед следующим переподключением экспортер запрашивает новый токен (`POST POLITECH_EXPORTER_AUTH_URL`, токен берётся из `account.token`)
и подключается с ним. Без `POLITECH_EXPORTER_AUTH_EMAIL`/`POLITECH_EXPORTER_AUTH_PASSWORD` поведение прежнее (в лог пишется предупреждение).
`POLITECH_EXPORTER_AUTH_EMAIL`, `POLITECH_EXPORTER_AUTH_PASSWORD` и токены — секреты.

## Метрики состояния сессии
- `pump_mqtt_connected` — 1/0
- `pump_mqtt_connections_total` — сколько раз сессия устанавливалась
- `pump_last_status_timestamp_seconds{device}` — для алерта «нет данных»
