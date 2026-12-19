## Why

Экспортер подключается к брокеру с JWT из `MQTT_PASSWORD`. Токен со временем протухает, после чего брокер отвечает на CONNECT отказом авторизации, а `StatusClient` бесконечно переподключается с тем же негодным токеном — метрики перестают обновляться, и помогает только ручной перезапуск с новым токеном.

## What Changes

- Новый HTTP-клиент `TokenClient` (`java.net.http.HttpClient`): `POST https://auth.politeh-controller.ru/api/user/login` с JSON `{"email","password"}` (контракт — `get-token.http`), возвращает токен из поля `account.token` ответа.
- `StatusClient` распознаёт отказ авторизации на CONNECT (CONNACK `BAD_USER_NAME_OR_PASSWORD` / `NOT_AUTHORIZED`) и перед следующим переподключением запрашивает новый токен через `TokenClient`; новый клиент подключается уже с ним.
- Текущий токен хранится в `StatusClient` в памяти (стартовое значение — `MQTT_PASSWORD`), а не берётся каждый раз из неизменяемого `Config`.
- Новые переменные окружения: `AUTH_EMAIL`, `AUTH_PASSWORD` (необязательные; если не заданы — обновление токена отключено, поведение как сейчас) и `AUTH_URL` (по умолчанию `https://auth.politeh-controller.ru/api/user/login`).
- Если запрос токена не удался — обычное переподключение с экспоненциальной задержкой, затем новая попытка.
- Тесты на `TokenClient` (локальный `com.sun.net.httpserver.HttpServer`) и дополнение `StatusClientTest` сценариями обновления токена.

## Capabilities

### New Capabilities
- `token-refresh`: получение нового токена авторизации по HTTP (контракт запроса/ответа, обработка ошибок, таймауты).

### Modified Capabilities
- `mqtt-session`: требование «Подключение» (password берётся из текущего токена) и «Переподключение» (при отказе авторизации перед реконнектом обновляется токен).
- `configuration`: новые переменные `AUTH_EMAIL`, `AUTH_PASSWORD`, `AUTH_URL`.

## Impact

- Код: `service/StatusClient.java`, новый `service/TokenClient.java`, `config/Config.java`, README.
- Тесты: новый `TokenClientTest`, расширенный `StatusClientTest`.
- Зависимости: новых нет (JDK `HttpClient`, Jackson уже подключён).
- Безопасность: в окружении появляются учётные данные аккаунта (email/пароль); токен и пароль не логируются.
- Формат ответа логина (см. `get-token.http`): JSON `{"account":{...,"token":"<JWT>"},"message":"Logged In","status":true}` — токен берётся из `account.token`.
