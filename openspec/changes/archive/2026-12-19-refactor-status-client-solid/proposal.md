## Why

`StatusClient` (≈475 строк) совмещает как минимум восемь ответственностей: сборку TLS/TrustStore, построение и подключение MQTT-клиента, жизненный цикл сессии, политику реконнекта (backoff), классификацию отказов авторизации и обновление токена, разбор входящих status, отправку freq, watchdog и учёт статистики сессии. Это нарушает SRP, а заодно OCP/DIP: класс жёстко завязан на конкретные `MqttClient.builder()`, `TokenClient`, `ObjectMapper`, `Executors`, а для тестов приходится открывать поля как package-private (`client`, `currentClientId`, `token`, `authFailed`) и подменять класс через `spy`. Любое изменение (новая политика реконнекта, другой тип команды, другой источник токена) требует правки одного большого класса.

## What Changes

- Разделить `StatusClient` на небольшие компоненты с одной ответственностью (пакет `ru.politech.pump.service` и подпакеты):
  - `TlsTrustFactory` — построение `TrustManagerFactory` из PEM (статический `trustManagerFactory` уходит из `StatusClient`).
  - `MqttClientFactory` (интерфейс) + `HiveMqClientFactory` — создание и конфигурация `Mqtt3AsyncClient` (SSL, keepalive, auth, listeners); единственное место, знающее про HiveMQ builder.
  - `AuthFailureDetector` — чистая функция классификации причины разрыва (`isAuthRejected`).
  - `TokenProvider` (интерфейс) + `RefreshingTokenProvider` — хранение текущего токена, флаг «нужно обновление», обновление через `TokenClient`; убирает `token`/`authFailed` из `StatusClient`.
  - `ReconnectPolicy` — расчёт задержки (экспоненциальный backoff 1,2,4,8,16,30) и сброс; без таймеров и MQTT.
  - `StatusMessageHandler` — разбор топика/JSON status и передача в `PumpMetrics`, обновление активности (`ActivityTracker`).
  - `FreqCommandSender` — формирование и отправка команды freq, учёт `lastFreqMs`.
  - `SessionStats` / `ActivityTracker` — счётчики сессии, времена последнего status/freq/активности, лог «Сессия закончилась».
  - `Watchdog` — периодическая проверка, зависит от узких интерфейсов, а не от `StatusClient`.
  - `StatusClient` остаётся оркестратором сессии (connect → subscribe → disconnect → reconnect) и делегирует всё перечисленное.
- Зависимости внедряются через конструктор и интерфейсы (DIP); `Main` собирает граф объектов (composition root).
- Убрать package-private поля «для тестов»; тесты переписать на новые компоненты (поведение проверяется через интерфейсы, без `spy`).
- Поведение, логи, метрики, топики и переменные окружения **не меняются** (чистый рефакторинг). Публичный конструктор `StatusClient(Config, PumpMetrics, TokenClient)` заменяется сборкой в `Main` — **BREAKING** только для внутреннего API.

## Capabilities

### New Capabilities
<!-- Новых пользовательских возможностей нет: рефакторинг без изменения поведения. -->

### Modified Capabilities
- `mqtt-session`: функциональные требования не меняются; добавляется требование к структуре — обязанности сессии (TLS, фабрика клиента, backoff, токен, watchdog, status-обработка, freq) реализованы отдельными заменяемыми компонентами с внедрением зависимостей, чтобы каждое существующее требование проверялось юнит-тестами без брокера и без `spy`.

## Impact

- Код: `src/main/java/ru/politech/pump/service/StatusClient.java` (разбивается), новые классы в `ru.politech.pump.service` (и/или подпакетах `mqtt`, `session`), `Main.java` (composition root).
- Тесты: `StatusClientTest` переписывается/делится по компонентам; `TokenClientTest` не затрагивается.
- Зависимости, формат конфигурации, `/metrics`, логи и сетевое поведение — без изменений.
- Риск: регрессии в конкурентной логике (устаревшие клиенты, единственный запланированный реконнект) — снижается переносом существующих тестовых сценариев 1-в-1.
