## 1. Конфигурация

- [x] 1.1 Добавить в `Config` поля `authUrl` (по умолчанию `https://auth.politeh-controller.ru/api/user/login`), `authEmail`, `authPassword` (последние два — необязательные, `null` если не заданы) и чтение их в `fromEnv()`
- [x] 1.2 Добавить метод `Config.tokenRefreshEnabled()` (true, только если заданы и email, и пароль)
- [x] 1.3 Обновить места создания `Config` (в т.ч. в `StatusClientTest`)

## 2. HTTP-клиент токена

- [x] 2.1 Создать `service/TokenClient` на `java.net.http.HttpClient` (конструктор принимает URI, email, password и `HttpClient`; таймауты connect 5 с, request 10 с)
- [x] 2.2 Реализовать `fetchToken()`: POST с JSON-телом, собранным через Jackson, заголовки `Content-Type: application/json` и `Accept-Encoding: gzip`, распаковка gzip-ответа
- [x] 2.3 Разбор ответа: 2xx + непустое поле `account.token` и `status != false`, иначе `IOException` с кодом статуса без пароля, токена и тела ответа
- [x] 2.4 Вынести путь к полю токена в константу

## 3. Обновление токена в StatusClient

- [x] 3.1 Добавить в `StatusClient` поле `volatile String token` (начальное значение — `configuration.password()`), использовать его в `connect()`
- [x] 3.2 Принимать `TokenClient` (nullable) в конструкторах `StatusClient`; в `Main` создавать его только при `tokenRefreshEnabled()`
- [x] 3.3 В `onDisconnected` определять отказ авторизации (`Mqtt3ConnAckException` с `BAD_USER_NAME_OR_PASSWORD` или `NOT_AUTHORIZED`) и выставлять флаг `authFailed`
- [x] 3.4 В задаче реконнекта перед `connectNew()` при `authFailed` запрашивать токен: при успехе сохранять и сбрасывать флаг, при ошибке логировать (без секретов) и продолжать реконнект с прежним токеном
- [x] 3.3a Считать отказом авторизации также `Mqtt3DisconnectException` с `decoding CONNACK` в сообщении, если соединение до этого не было установлено (брокер возвращает нестандартный код CONNACK)
- [x] 3.5 Если обновление токена не настроено — писать предупреждение при отказе авторизации

## 4. Тесты

- [x] 4.1 Создать `TokenClientTest` на локальном `com.sun.net.httpserver.HttpServer`: успешный логин и содержимое запроса (метод, заголовок, JSON-тело)
- [x] 4.2 `TokenClientTest`: спецсимволы в учётных данных, gzip-ответ, статус 401/500, невалидный JSON, нет `account.token`, пустой токен, `status: false`, таймаут
- [x] 4.3 В `StatusClientTest` добавить группу `TokenRefresh`: отказ авторизации (оба кода CONNACK) → запрос токена и подключение с новым токеном
- [x] 4.4 `StatusClientTest`: ошибка запроса токена → реконнект с прежним токеном, следующий отказ повторяет запрос
- [x] 4.5 `StatusClientTest`: обновление не настроено (`TokenClient == null`) и иная причина разрыва → запрос токена не выполняется
- [x] 4.3a `StatusClientTest`: недекодируемый CONNACK до установки соединения → запрос токена; после установленного соединения → токен не запрашивается
- [x] 4.6 Запустить `mvn -q test`, убедиться, что все тесты проходят

## 5. Документация

- [x] 5.1 Описать `AUTH_URL`, `AUTH_EMAIL`, `AUTH_PASSWORD` в README (отметить, что это секреты)
