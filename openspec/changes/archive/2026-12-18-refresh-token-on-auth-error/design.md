## Context

`StatusClient` подключается с `password = configuration.password()` (JWT из `MQTT_PASSWORD`), а `Config` — неизменяемый record. Когда токен протухает, брокер отвечает CONNACK с кодом отказа; HiveMQ завершает `send()` исключением `Mqtt3ConnAckException` и вызывает disconnected-listener (`onDisconnected`) с этим исключением в `ctx.getCause()`. Далее срабатывает обычный `scheduleReconnect()`, который пересоздаёт клиент, но с тем же токеном — цикл бесконечен.

Получить новый токен можно запросом `POST https://auth.politeh-controller.ru/api/user/login` с телом `{"email","password"}` (`get-token.http`). Успешный ответ — JSON вида `{"account":{"ID":…,"uuid":"…","token":"<JWT>",…},"message":"Logged In","status":true}`; токен лежит в `account.token`.

## Goals / Non-Goals

**Goals:**
- Автоматически получать новый токен при отказе авторизации и подключаться с ним без перезапуска.
- Изолировать HTTP-логику в отдельном классе, который легко тестировать.
- Не менять поведение, если учётные данные для логина не заданы.

**Non-Goals:**
- Упреждающее обновление по сроку действия JWT (`exp`) — только реакция на отказ.
- Сохранение токена на диск между запусками.
- Обновление токена по другим причинам (сетевые сбои, таймауты status).

## Decisions

**1. `TokenClient` на `java.net.http.HttpClient`.** Новых зависимостей нет, таймауты (connect 5 с, request 10 с) задаются из коробки; Jackson уже есть для разбора ответа. Конструктор принимает `URI`, email, password и `HttpClient` (для тестов); метод `String fetchToken() throws IOException, InterruptedException` синхронный. Альтернатива — OkHttp/Apache HttpClient: избыточно ради одного запроса.

**2. Тело запроса строится через Jackson (`ObjectMapper`), а не конкатенацией строк** — email/пароль могут содержать спецсимволы. Заголовки: `Content-Type: application/json`, `Accept-Encoding: gzip` (как в контракте); ответ в gzip распаковывается, если пришёл с `Content-Encoding: gzip`.

**3. Разбор ответа:** 2xx и JSON с непустым строковым полем `account.token` → токен; иначе `IOException` с кодом статуса (тело ответа в сообщение не включается, чтобы не утекли секреты). Поле `status` (boolean) не используется как единственный критерий: достаточно наличия токена; если `status` явно `false`, ответ считается неуспешным. Путь к полю вынесен в константу.

**4. Определение отказа авторизации.** В `onDisconnected` проверяем `ctx.getCause()`: `Mqtt3ConnAckException` с `getMqttMessage().getReturnCode()` ∈ {`BAD_USER_NAME_OR_PASSWORD`, `NOT_AUTHORIZED`}. При этом выставляется volatile-флаг `authFailed`. Альтернатива — ловить в `whenComplete` у `connect()`: но тогда нужно отдельно учитывать устаревших клиентов; в `onDisconnected` проверка `currentClientId` уже есть. Отказ на CONNECT приходит и в `connect().whenComplete`, и в listener — флаг ставится только в listener, чтобы не дублировать.

**Уточнение (по логам реального брокера).** Брокер на просроченный токен отвечает CONNACK с нестандартным кодом, который HiveMQ не декодирует: клиент бросает не `Mqtt3ConnAckException`, а `Mqtt3DisconnectException` с сообщением `Exception while decoding CONNACK: wrong return code` (источник `CLIENT`). Поэтому отказом авторизации также считается `Mqtt3DisconnectException`, сообщение которого содержит `decoding CONNACK`, **если соединение до этого не было установлено** (`connectedAtMs == 0`) — так обрыв уже работавшей сессии не вызывает лишних запросов токена.

**5. Токен в `StatusClient`.** Поле `private volatile String token`, инициализируется `configuration.password()`; `connect()` использует его. `Config` остаётся неизменяемым. Альтернатива — отдельный `TokenHolder`: лишняя абстракция для одного поля.

**6. Где обновлять токен.** В задаче реконнекта (`scheduleReconnect` → scheduler-поток), перед `connectNew()`: если `authFailed` и `tokenClient != null` — вызвать `fetchToken()`, при успехе сохранить токен и сбросить флаг. Так HTTP-вызов не блокирует потоки HiveMQ, а экспоненциальная задержка автоматически ограничивает частоту запросов к auth-серверу. Если `fetchToken()` бросил исключение — логируем (без секретов), флаг остаётся, токен прежний; `connectNew()` всё равно выполняется и снова получит отказ → следующий цикл повторит попытку. Альтернатива — не подключаться, пока токен не получен: сложнее и без выгоды (отказ дёшев и даёт тот же backoff).

**7. Отключаемость.** `StatusClient` получает `TokenClient` (nullable) в конструкторе; `Main` создаёт его только при заданных `AUTH_EMAIL` и `AUTH_PASSWORD`. Без них при отказе авторизации пишется предупреждение, что обновление токена не настроено.

**8. Конфигурация.** В `Config` добавляются `authUrl` (по умолчанию `https://auth.politeh-controller.ru/api/user/login`), `authEmail`, `authPassword` (последние два — могут быть `null`). Тестовый конструктор `StatusClient` расширяется параметром `TokenClient`.

## Risks / Trade-offs

- [Формат ответа логина может измениться на стороне сервера] → путь к полю токена вынесен в константу; тесты фиксируют контракт из `get-token.http`.
- [Auth-сервер недоступен → частые запросы] → запрос происходит только в рамках реконнекта с backoff 1…30 с.
- [Учётные данные аккаунта в окружении] → не логируются; в README отметить, что это секреты.
- [Код отказа, отличный от ожидаемых (например, брокер просто рвёт TCP)] → токен не обновится; обновление только по явному отказу CONNACK (стандартные коды или недекодируемый CONNACK до установки соединения).
- [Гонка: токен обновляется в scheduler-потоке, читается в `connect()`] → поле `volatile`, `connect()` вызывается из того же потока после обновления.

## Migration Plan

Обратно совместимо: без `AUTH_EMAIL`/`AUTH_PASSWORD` поведение прежнее. Для включения — добавить две переменные окружения и перезапустить. Откат — удалить переменные.

## Open Questions

- ~~Какой код CONNACK возвращает брокер для просроченного JWT~~ — выяснено по логам: нестандартный код, HiveMQ выдаёт `Mqtt3DisconnectException: Exception while decoding CONNACK: wrong return code`; обрабатывается наравне с `BAD_USER_NAME_OR_PASSWORD` и `NOT_AUTHORIZED`.
