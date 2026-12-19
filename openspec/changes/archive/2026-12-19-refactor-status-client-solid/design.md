## Context

`StatusClient` — единственный класс MQTT-сессии (~475 строк). Он одновременно: строит `TrustManagerFactory` из PEM, собирает HiveMQ-клиент, подключается/подписывается, считает backoff, классифицирует отказ авторизации, хранит и обновляет токен, разбирает status, шлёт freq, ведёт статистику сессии и запускает watchdog. Для тестов открыты package-private поля (`client`, `currentClientId`, `token`, `authFailed`), а методы `buildClient`/`connect` подменяются через Mockito `spy`.

Ограничения: Java 17, Lombok только `val`/`var`, Maven + shade, логи/javadoc на русском, поведение и логи сохраняются (см. спеки `mqtt-session`, `status-ingestion`, `token-refresh`).

## Goals / Non-Goals

**Goals:**
- Каждая обязанность — отдельный класс с одной причиной для изменения (SRP).
- Новое поведение добавляется расширением, а не правкой оркестратора: другая политика реконнекта, другой способ создания клиента (OCP).
- Зависимости — интерфейсы, внедряются через конструктор; сборка в `Main` (DIP).
- Узкие интерфейсы под потребителя (ISP): watchdog не видит всего `StatusClient`.
- Тесты без `spy` и без package-private полей.

**Non-Goals:**
- Изменение протокола, топиков, метрик, формата логов, конфигурации.
- Смена MQTT-библиотеки, введение DI-фреймворка, переход на реактивный/Kotlin/иной стек.
- Рефакторинг `PumpMetrics`, `Config`, `TokenClient` (кроме использования через интерфейс).

## Decisions

### 1. Разбиение по ответственностям (SRP)

| Компонент | Ответственность | Зависимости |
|---|---|---|
| `StatusClient` | оркестрация: connect → subscribe → disconnect → reconnect, stop | `MqttClientFactory`, `TokenProvider`, `ReconnectPolicy`, `SessionTracker`, `StatusMessageHandler`, `FreqCommandSender`, `ScheduledExecutorService`, `Config` |
| `TlsTrustFactory` | PEM → `TrustManagerFactory` | — |
| `MqttClientFactory` / `HiveMqClientFactory` | создать `Mqtt3AsyncClient` (SSL, host/port, clientId, listeners) | `Config`, `TrustManagerFactory` |
| `AuthFailureDetector` | `isAuthRejected(cause, wasConnected)` — чистая функция | — |
| `TokenProvider` / `RefreshingTokenProvider` | `currentToken()`, `markAuthRejected()`, `refreshIfNeeded()` | `TokenClient` (nullable → `NoRefresh`/пустая реализация) |
| `ReconnectPolicy` | `nextDelaySec()`, `reset()` — 1,2,4,8,16,30 | — |
| `SessionTracker` | время подключения, счётчик status, `lastActivity`, `lastStatus/lastFreq` по устройствам, сводка «Сессия закончилась» | `LongSupplier clock` |
| `StatusMessageHandler` | топик → устройство, JSON → `PumpStatus`, метрики, отметка активности | `PumpMetrics`, `SessionTracker`, `ObjectMapper` |
| `FreqCommandSender` | формат payload/топика freq, публикация, отметка `lastFreq` | `Config`, `SessionTracker`, `Supplier<Mqtt3AsyncClient>` |
| `Watchdog` | период 5 с: DISCONNECTED/тишина/повтор freq | `SessionHealth` (узкий интерфейс), `SessionTracker`, `FreqCommandSender`, `Config`, `clock` |

Альтернатива: оставить один класс и вынести только статические утилиты. Отклонено — не решает проблему состояния (токен, статистика, backoff) и тестируемости.

### 2. Интерфейсы только там, где есть вторая реализация или граница с внешним миром (DIP, без оверинжиниринга)

Интерфейсы: `MqttClientFactory` (граница с HiveMQ), `TokenProvider` (граница с HTTP-авторизацией и «обновление отключено»), `ReconnectPolicy` (заменяемая стратегия), `SessionHealth` для watchdog (ISP): `state()`, `requestReconnect()`, `forceDisconnect()`, `hasReconnectScheduled()`. `AuthFailureDetector`, `TlsTrustFactory`, `StatusMessageHandler` — конкретные классы, их роль не требует подмены.

`TokenProvider` убирает `if (tokenClient == null)` из оркестратора: в `Main` выбирается `RefreshingTokenProvider(tokenClient, password)` или `StaticTokenProvider(password)` (null-object).

### 3. Обработка событий устаревших клиентов остаётся в `StatusClient`

Сверка `clientId` с `currentClientId` и правило «один запланированный реконнект» (`AtomicBoolean`) — часть жизненного цикла сессии, поэтому остаются в оркестраторе. `MqttClientFactory.create(clientId, listener)` принимает интерфейс-слушатель (`onConnected(clientId)`, `onDisconnected(clientId, ctx)`), а не ссылку на `StatusClient`.

### 4. Состояние: один владелец на каждое поле

`token/authFailed` → `RefreshingTokenProvider`; `attempts` → `ReconnectPolicy`; `connectedAtMs/sessionMsgs/lastRealStatusMs/lastActivityMs/lastStatusMs/lastFreqMs` → `SessionTracker`; `client/currentClientId/reconnectScheduled/stopping` → `StatusClient`. Package-private поля «для тестов» удаляются; тесты проверяют наблюдаемые эффекты (вызовы фабрики, метрик, планировщика).

### 5. Расположение

Новые классы — в `ru.politech.pump.service` (оркестратор, tracker, sender, handler, watchdog) и `ru.politech.pump.mqtt` (фабрика клиента, TLS, детектор отказов) — по границе «знает про HiveMQ / не знает». `Main` — composition root.

Альтернатива: DI-фреймворк (Guice/Dagger). Отклонено — проект мал, ручная сборка в `Main` прозрачнее и не добавляет зависимостей в fat jar.

## Risks / Trade-offs

- [Регрессия в гонках реконнекта (устаревшие клиенты, единственный запланированный реконнект)] → оставить логику в одном классе, перенести существующие тесты 1-в-1 до удаления старых.
- [Больше классов и индирекции] → интерфейсы только на границах (п. 2); конкретные классы без лишних абстракций.
- [Изменение логов при переносе] → тексты сообщений копируются без правок; логгер каждого класса даёт другое имя в `slf4j-simple` — принять как допустимое отличие формата, не содержания.
- [Потокобезопасность выносимого состояния] → сохранить `volatile`/`Atomic*`/`ConcurrentHashMap` как есть; `SessionTracker` не вводит новых блокировок.

## Migration Plan

1. Добавить новые классы и юнит-тесты к ним, не трогая `StatusClient`.
2. Переключить `StatusClient` на компоненты, прогнать существующий `StatusClientTest`, затем переписать его без `spy` и package-private полей.
3. Обновить `Main` (composition root); `mvn verify`.
4. Откат — `git revert` коммита рефакторинга; внешнего API/конфигурации/данных нет.

## Open Questions

- Выделять ли `Watchdog` в отдельный планируемый компонент со своим `ScheduledExecutorService` или оставить общий планировщик с реконнектами (по умолчанию — общий, как сейчас).
