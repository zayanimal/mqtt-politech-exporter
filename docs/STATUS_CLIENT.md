# StatusClient — логика и архитектура

> **Структура пакетов `ru.politech.pump`** (после рефакторинга по SOLID; интерфейсы лежат в корне пакета, реализации — в подпакете `impl`). Логика ниже сохранена, но раскладена по компонентам:
> - `session` — интерфейс `SessionHealth`; `session.impl` — `StatusClient` (оркестратор: connect → subscribe → disconnect → reconnect, `stop`), `SessionTracker` (времена и счётчики сессии), `ClientHolder`, `Watchdog` (`check`);
> - `token` — интерфейс `TokenProvider`; `token.impl` — `RefreshingTokenProvider`/`StaticTokenProvider` (`token`, `authFailed`, `refreshTokenIfNeeded`), `TokenClient`;
> - `reconnect` — интерфейс `ReconnectPolicy`; `reconnect.impl` — `ExponentialBackoffPolicy` (`attempts`, задержки 1…30 с);
> - `message` — `StatusMessageHandler` (`onPublish`), `FreqCommandSender` (`sendFreq`);
> - `mqtt` — `HiveMqClientFactory` (`buildClient`/`connect`), `TlsTrustFactory` (`trustManagerFactory`), `AuthFailureDetector` (`isAuthRejected`);
> - `di` — граф описан в `AppModule` и собирается Dagger на этапе компиляции (`DaggerAppComponent`); `Main` только запускает его.
>
> Имена методов в тексте ниже соответствуют прежнему `StatusClient`.

Файл: `src/main/java/ru/politech/pump/session/impl/StatusClient.java`

## 1. Назначение

`StatusClient` — MQTT-клиент (HiveMQ, MQTT 3.1.1, TLS), который:

1. подключается к брокеру под учётной записью пользователя (`username = userUuid`, `password = token`);
2. подписывается на `/dev/{user}/+/status/#`;
3. разбирает входящие JSON-сообщения `status` в `PumpStatus` и передаёт их в `PumpMetrics`;
4. просит устройство присылать `status` каждые `freq` секунд (команда `freq`);
5. **сам поддерживает сессию бесконечно**: переподключается при любом разрыве, при «тихом» зависании соединения и при просроченном токене.

Само устройство `status` не шлёт, пока ему не отправлена команда `freq` — поэтому клиент отправляет её после каждой подписки и повторяет, если устройство замолчало.

## 2. Зависимости

| Компонент | Роль |
|---|---|
| `Config` | host, port, userUuid, пароль (начальный токен), `device`, `freqSec`, `statusTimeoutSec`, `statusTopicFilter`, `trustPemPath` |
| `PumpMetrics` | `update(device, status)`, `mqttConnected()`, `mqttDisconnected()`, `parseError()` |
| `TokenClient` (опционально) | `fetchToken()` — получение нового токена при отказе авторизации; `null` — обновление отключено |
| `ScheduledExecutorService` | один daemon-поток `mqtt-watchdog`: watchdog и отложенные реконнекты |
| `LongSupplier clock` | источник времени в мс (в тестах подменяется) |
| `ObjectMapper` (Jackson) | разбор JSON `status` |

Конструкторы: публичные (`Config, PumpMetrics[, TokenClient]`) и package-private для тестов (подмена `clock` и `scheduler`).

## 3. Состояние класса

| Поле | Тип | Назначение |
|---|---|---|
| `client` | `volatile Mqtt3AsyncClient` | текущий MQTT-клиент (меняется при каждом реконнекте) |
| `currentClientId` | `volatile String` | id актуального клиента; по нему отбрасываются события устаревших клиентов |
| `token` | `volatile String` | текущий пароль CONNECT; сначала `config.password()`, потом обновляется |
| `authFailed` | `volatile boolean` | последний CONNECT отклонён по авторизации — перед реконнектом нужен новый токен |
| `connectedAtMs` | `volatile long` | момент подключения; `0` — не подключены |
| `lastRealStatusMs` | `volatile long` | момент последнего полученного `status` |
| `lastActivityMs` | `volatile long` | «сердцебиение»: последнее подключение или `status` |
| `attempts` | `volatile int` | число подряд неудачных попыток (для backoff) |
| `stopping` | `volatile boolean` | идёт остановка приложения — реконнекты запрещены |
| `sessionMsgs` | `AtomicInteger` | число `status` в текущей сессии |
| `reconnectScheduled` | `AtomicBoolean` | гарантирует не более одного запланированного реконнекта |
| `lastStatusMs` | `ConcurrentHashMap<String, Long>` | время последнего `status` по устройствам |
| `lastFreqMs` | `ConcurrentHashMap<String, Long>` | время последней отправки `freq` по устройствам |
| `trust` | `TrustManagerFactory` | TLS-доверие из PEM; `null` — системные сертификаты |

Поля `client`, `currentClientId`, `token`, `authFailed` — package-private для доступа из тестов.

### Потоки

| Поток | Что исполняет |
|---|---|
| main | `start()`, `stop()` |
| event-loop HiveMQ | `onConnected`, `onDisconnected`, `onPublish`, колбэки `whenComplete` |
| `mqtt-watchdog` | `check()` (каждые 5 с) и задача реконнекта из `scheduleReconnect()` |

Видимость данных между потоками обеспечивается `volatile`; атомарные операции — через `Atomic*` и `ConcurrentHashMap`.

## 4. Жизненный цикл

### 4.1. `start()`

1. Если задан `trustPemPath` — `trustManagerFactory(path)` загружает все сертификаты из PEM в пустой `KeyStore` и строит `TrustManagerFactory`.
2. Если `device` не задан — предупреждение в лог.
3. `connectNew()` — первое подключение.
4. `scheduler.scheduleWithFixedDelay(this::check, 5, 5, SECONDS)` — запуск watchdog.

### 4.2. `connectNew()`

- генерирует `clientId = <userUuid>_<random UUID>` (как делает мобильное приложение);
- записывает `currentClientId`, затем создаёт клиент `buildClient(clientId)` и вызывает `connect(client)`.

**Каждое переподключение — это новый клиент с новым clientId**, а не reconnect старого. Это исключает проблемы с «залипшей» сессией на брокере.

### 4.3. `buildClient(clientId)`

- `MqttClient.builder().useMqttVersion3()`, identifier, host, port;
- `connectedListener → onConnected(clientId)`, `disconnectedListener → onDisconnected(clientId, ctx)`;
- SSL: `sslWithDefaultConfig()` либо `sslConfig().trustManagerFactory(trust)`;
- `publishes(ALL, this::onPublish)` — глобальный обработчик всех входящих publish.

Обработчики замыкают `clientId`, поэтому позже можно определить, от какого именно клиента пришло событие.

### 4.4. `connect(client)`

CONNECT с `keepAlive = 15 с`, `cleanSession = true`, `username = userUuid`, `password = token (UTF-8)`. При ошибке — лог; реконнект запускается через `onDisconnected`.

- **keepalive 15 с** — клиент сам обнаруживает мёртвый TCP.
- **cleanSession** — брокер не хранит старые подписки.

### 4.5. `onConnected(clientId)`

1. Если `clientId != currentClientId` — игнорировать (устаревший клиент).
2. Сбросить `attempts`, `sessionMsgs`; записать `connectedAtMs` и `lastActivityMs`; `metrics.mqttConnected()`.
3. Подписаться на `statusTopicFilter` с QoS 1.
4. Результат подписки:
   - ошибка → `disconnect()` (сработает `onDisconnected` → реконнект);
   - успех → `sendFreq(device)`.

### 4.6. `onDisconnected(clientId, ctx)`

1. Устаревший клиент — игнорировать.
2. `metrics.mqttDisconnected()`.
3. Если сессия была (`connectedAtMs > 0`) — обнулить и залогировать итоги: длительность, число `status`, сколько секунд шёл поток `status`.
4. Если `stopping` — выйти без реконнекта.
5. Проверить причину: `isAuthRejected(cause, wasConnected)`; если да — `authFailed = true` (и предупреждение, если `tokenClient == null`).
6. `scheduleReconnect()`.

### 4.7. `isAuthRejected(cause, wasConnected)`

Отказ авторизации считается, если:
- `Mqtt3ConnAckException` с кодом `BAD_USER_NAME_OR_PASSWORD` или `NOT_AUTHORIZED`; **или**
- до установки соединения (`!wasConnected`) пришёл `Mqtt3DisconnectException` с сообщением «decoding CONNACK». Так брокер отвечает на просроченный токен нестандартным кодом, который HiveMQ не может декодировать.

### 4.8. `scheduleReconnect()`

- Только один запланированный реконнект одновременно (`reconnectScheduled.compareAndSet(false, true)`); при `stopping` — ничего.
- Задержка — экспоненциальный backoff: `min(30, 2^min(attempts++, 5))` → 1, 2, 4, 8, 16, 30, 30… секунд.
- Задача в планировщике:
  1. запомнить старый клиент, сбросить `reconnectScheduled`;
  2. `oldClient.disconnect()` (для уже разорванного завершится ошибкой — это нормально);
  3. `refreshTokenIfNeeded()`;
  4. `connectNew()`;
  5. при исключении — лог и повторный `scheduleReconnect()`.

Попытки считаются бесконечно; `attempts` обнуляется только при успешном `onConnected`.

### 4.9. `refreshTokenIfNeeded()`

Работает, только если `authFailed && tokenClient != null`. Вызывает `tokenClient.fetchToken()`, кладёт результат в `token`, сбрасывает `authFailed`. При ошибке оставляет прежний токен (следующий реконнект попробует снова); `InterruptedException` восстанавливает флаг прерывания.

### 4.10. `onPublish(publish)`

1. Топик режется по `/`: `/dev/<user>/<device>/status/…` → `["", "dev", user, device, "status", …]`.
2. Если частей меньше 5 или `parts[4] != "status"` — лог и выход.
3. JSON → `PumpStatus` (Jackson); `metrics.update(device, status)`.
4. Обновляются `lastActivityMs`, `lastStatusMs[device]`, `lastRealStatusMs`, `sessionMsgs`; лог давления, тока и uptime.
5. Любое исключение → `metrics.parseError()` и предупреждение.

### 4.11. `sendFreq(device)`

Записывает `lastFreqMs[device]` и публикует с QoS 1 в `/dev/<userUuid>/<device>/in/freq/0`:

```json
{"cmd_type":8,"num":18,"freq":<freqSec>,"req_num":0}
```

Это та же команда, что отправляет приложение. Ошибка публикации только логируется.

### 4.12. `check()` — watchdog

Запускается каждые 5 с; всё тело обёрнуто в `try/catch`, чтобы исключение не остановило `scheduleWithFixedDelay`.

| Состояние клиента | Действие |
|---|---|
| `DISCONNECTED` и реконнект не запланирован | `scheduleReconnect()` (страховка на случай потерянного события) |
| `CONNECTED` и `now − lastActivityMs > statusTimeoutSec` | `lastActivityMs = now` (чтобы не спамить), `disconnect()` → `onDisconnected` → реконнект |
| `CONNECTED`, но устройство молчит: `now − max(lastStatus, lastFreq) > 3 × freqSec` | `sendFreq(device)` |

### 4.13. `stop()`

`stopping = true` → `scheduler.shutdownNow()` → `client.disconnect().get(5 с)`. Ошибки отключения логируются. Флаг `stopping` не даёт `onDisconnected` и `scheduleReconnect` запустить новый реконнект.

## 5. Защита от гонок

1. **Устаревшие клиенты.** После реконнекта старый клиент ещё может сгенерировать `connected`/`disconnected`. Каждое событие несёт `clientId`, и если он не равен `currentClientId`, событие игнорируется.
2. **Единственный реконнект.** `AtomicBoolean reconnectScheduled` не даёт `onDisconnected` и watchdog запланировать два реконнекта подряд.
3. **Остановка.** `stopping` проверяется в `check`, `onDisconnected`, `scheduleReconnect`.
4. **Видимость.** Все поля, которыми обмениваются потоки, — `volatile`/`Atomic*`/`ConcurrentHashMap`. Составные операции (`attempts++`) безопасны только потому, что выполняются после успешного CAS.

## 6. Схема работы

```
start()
  └─ connectNew() ── новый clientId ──► CONNECT (token, keepalive 15 с)
        │
        ├─ onConnected ──► SUBSCRIBE /dev/{user}/+/status/# ──► sendFreq()
        │                                   │
        │                    onPublish ◄────┘  status → metrics, lastActivity
        │
        ├─ onDisconnected ─► (authFailed?) ─► scheduleReconnect()
        │                                          │ backoff 1..30 с
        │                                          ▼
        │                       old.disconnect() → refreshToken → connectNew()
        │
        └─ watchdog check() каждые 5 с:
             DISCONNECTED без реконнекта → scheduleReconnect()
             тишина > statusTimeoutSec   → disconnect() → реконнект
             тишина > 3×freq             → sendFreq()
```

## 7. Параметры, влияющие на поведение

| Параметр | Влияние |
|---|---|
| `freqSec` | период `status` от устройства; порог повторной отправки `freq` = `3 × freqSec` |
| `statusTimeoutSec` | через сколько секунд тишины при живом соединении принудительно переподключаться |
| `device` | устройство, которому шлётся `freq`; пусто — только предупреждение |
| `trustPemPath` | PEM с сертификатом брокера/CA; пусто — системное хранилище |
| `password` / `POLITECH_EXPORTER_AUTH_EMAIL`+`POLITECH_EXPORTER_AUTH_PASSWORD` | начальный токен и возможность его автообновления |
