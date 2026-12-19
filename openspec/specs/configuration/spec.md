# configuration Specification

## Purpose
Настройка экспортера через переменные окружения (класс `Config`).

## Requirements

### Requirement: Параметры читаются из окружения
Система SHALL читать все настройки из переменных окружения; пустое или пробельное значение SHALL приравниваться к отсутствующему.

| Переменная | По умолчанию | Назначение |
|---|---|---|
| `POLITECH_EXPORTER_MQTT_HOST` | — (обязательна) | хост брокера |
| `POLITECH_EXPORTER_MQTT_PORT` | `8883` | порт брокера (TLS) |
| `POLITECH_EXPORTER_MQTT_USER_UUID` | — (обязательна) | username и часть топика |
| `POLITECH_EXPORTER_MQTT_PASSWORD` | — (обязательна) | JWT из CONNECT |
| `POLITECH_EXPORTER_MQTT_TRUST_PEM` | не задана | путь к PEM с сертификатом брокера / приватного CA |
| `POLITECH_EXPORTER_METRICS_PORT` | `9400` | порт HTTP `/metrics` |
| `POLITECH_EXPORTER_STATUS_TIMEOUT_SEC` | `45` | порог «тишины» для watchdog |
| `POLITECH_EXPORTER_MQTT_DEVICES` | — (обязательна) | список uuid устройств через запятую |
| `POLITECH_EXPORTER_STATUS_FREQ_SEC` | `10` | период status, запрашиваемый у устройства |

#### Scenario: Обязательная переменная не задана
- **WHEN** любая из `POLITECH_EXPORTER_MQTT_HOST`, `POLITECH_EXPORTER_MQTT_USER_UUID`, `POLITECH_EXPORTER_MQTT_PASSWORD`, `POLITECH_EXPORTER_MQTT_DEVICES`, `POLITECH_EXPORTER_AUTH_URL` не задана
- **THEN** запуск завершается `IllegalStateException` с именем переменной

#### Scenario: Список устройств
- **WHEN** `POLITECH_EXPORTER_MQTT_DEVICES="d1, d2,,d3"`
- **THEN** devices = `[d1, d2, d3]` (пробелы обрезаны, пустые элементы отброшены)

### Requirement: Фильтр подписки
Система SHALL подписываться на фильтр `/dev/<POLITECH_EXPORTER_MQTT_USER_UUID>/+/status/#`.

#### Scenario: Формирование фильтра
- **WHEN** `POLITECH_EXPORTER_MQTT_USER_UUID=u1`
- **THEN** фильтр равен `/dev/u1/+/status/#`

### Requirement: Параметры обновления токена
Система SHALL читать из окружения параметры обновления токена: `POLITECH_EXPORTER_AUTH_URL` (обязательный, без значения по умолчанию), `POLITECH_EXPORTER_AUTH_EMAIL` и `POLITECH_EXPORTER_AUTH_PASSWORD` (необязательные). Обновление токена SHALL быть включено только если заданы и `POLITECH_EXPORTER_AUTH_EMAIL`, и `POLITECH_EXPORTER_AUTH_PASSWORD`.

#### Scenario: Учётные данные заданы
- **WHEN** заданы `POLITECH_EXPORTER_AUTH_EMAIL` и `POLITECH_EXPORTER_AUTH_PASSWORD`
- **THEN** при отказе авторизации выполняется запрос нового токена

#### Scenario: Учётные данные не заданы
- **WHEN** `POLITECH_EXPORTER_AUTH_EMAIL` или `POLITECH_EXPORTER_AUTH_PASSWORD` не заданы
- **THEN** запуск не завершается ошибкой, обновление токена отключено

#### Scenario: URL логина не задан
- **WHEN** `POLITECH_EXPORTER_AUTH_URL` не задан
- **THEN** запуск завершается `IllegalStateException` с именем переменной
