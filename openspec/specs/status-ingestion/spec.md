# status-ingestion Specification

## Purpose
Разбор входящих MQTT-сообщений status в `PumpStatus` и передача в метрики.

## Requirements

### Requirement: Определение топика status
Система SHALL считать сообщение статусом, если топик, разбитый по `/`, имеет ≥5 частей и `parts[4] == "status"`; идентификатор устройства SHALL браться из `parts[3]`.

#### Scenario: Топик status
- **WHEN** пришло сообщение в `/dev/u1/d1/status/`
- **THEN** payload разбирается, устройство = `d1`

#### Scenario: Чужой топик
- **WHEN** пришло сообщение в иной топик
- **THEN** оно логируется (INFO) и игнорируется

### Requirement: Разбор payload
Payload SHALL разбираться как JSON (UTF-8) в `PumpStatus`; неизвестные поля SHALL игнорироваться. Отсутствующие поля остаются `null`.

Поля `PumpStatus`: uuid, type, fw_ver, controlMode, pressureUnits, pressureMin, pressureMax, currentPressureMpa, waterValue, instantWaterValue, consumptionState, pumpWorkingTime, isLeak, isWorking, currentAmperage, levels, errorCode, enabled, reconn, uptime, hs, hmf, hf.

#### Scenario: Некорректный JSON
- **WHEN** payload не разбирается
- **THEN** увеличивается счётчик ошибок разбора, пишется предупреждение, обработка продолжается

### Requirement: Учёт активности
При каждом успешно разобранном status система SHALL обновить время последней активности (общее и по устройству) и счётчик сообщений сессии.

#### Scenario: Успешный status
- **WHEN** status устройства `d1` разобран
- **THEN** сбрасывается отсчёт тишины watchdog и учитывается время последнего status для `d1`
