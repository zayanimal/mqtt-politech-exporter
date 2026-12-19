# metrics-export Specification

## Purpose
Публикация метрик Prometheus на HTTP `/metrics` (классы `PumpMetrics`, `Metric`, `Main`).

## Requirements

### Requirement: HTTP-эндпоинт
Система SHALL поднять HTTP-сервер Prometheus на `POLITECH_EXPORTER_METRICS_PORT` и отдавать `/metrics`.

#### Scenario: Запрос метрик
- **WHEN** Prometheus запрашивает `GET /metrics` на `POLITECH_EXPORTER_METRICS_PORT`
- **THEN** возвращаются все зарегистрированные метрики `pump_*`

### Requirement: Метрики по устройству
Для каждого status система SHALL обновить gauge с меткой `device`. Поле со значением `null` SHALL пропускаться (предыдущее значение не сбрасывается). Булевы значения SHALL превращаться в 1/0.

| Метрика | Источник |
|---|---|
| `pump_pressure_mpa` | currentPressureMpa |
| `pump_pressure_min` / `pump_pressure_max` | pressureMin / pressureMax |
| `pump_amperage` | currentAmperage |
| `pump_water_value` / `pump_instant_water_value` | waterValue / instantWaterValue |
| `pump_working_time` | pumpWorkingTime |
| `pump_working` / `pump_leak` / `pump_enabled` / `pump_consumption_state` | isWorking / isLeak / enabled / consumptionState (0/1) |
| `pump_error_code` | errorCode (0 = нет ошибки) |
| `pump_levels` / `pump_control_mode` | levels / controlMode |
| `pump_device_reconnects` | reconn |
| `pump_device_uptime_seconds` | uptime |
| `pump_device_hs` / `pump_device_hmf` / `pump_device_hf` | hs / hmf / hf |

#### Scenario: Частичный status
- **WHEN** в status нет `currentAmperage`
- **THEN** `pump_amperage{device}` не меняется

### Requirement: Служебные метрики устройства
Система SHALL публиковать:
- `pump_firmware{device,type,fw_ver}` = 1 (info);
- `pump_last_status_timestamp_seconds{device}` — unix-время приёма последнего status;
- `pump_status_messages_total{device}` — принятые status.

#### Scenario: Приём status
- **WHEN** разобран status устройства `d1`
- **THEN** `pump_last_status_timestamp_seconds{device="d1"}` = текущее время, `pump_status_messages_total{device="d1"}` увеличен на 1, а `pump_firmware` отражает type и fw_ver (пустая строка, если fw_ver отсутствует)

### Requirement: Метрики сессии
Система SHALL публиковать:
- `pump_mqtt_connected` — 1/0;
- `pump_mqtt_connections_total` — число установленных сессий, включая первую;
- `pump_status_parse_errors_total` — ошибки разбора.

#### Scenario: Подключение и разрыв
- **WHEN** сессия установлена
- **THEN** `pump_mqtt_connected` = 1 и `pump_mqtt_connections_total` увеличивается
- **WHEN** сессия разорвана
- **THEN** `pump_mqtt_connected` = 0
