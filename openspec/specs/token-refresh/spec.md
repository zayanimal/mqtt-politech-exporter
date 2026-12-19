# token-refresh Specification

## Purpose
Получение нового MQTT-токена по HTTP у сервера авторизации (класс `TokenClient`).

## Requirements

### Requirement: Запрос токена по HTTP
Система SHALL запрашивать токен через `POST` на `POLITECH_EXPORTER_AUTH_URL` с заголовком `Content-Type: application/json` и телом `{"email":"<POLITECH_EXPORTER_AUTH_EMAIL>","password":"<POLITECH_EXPORTER_AUTH_PASSWORD>"}`, а из успешного ответа (HTTP 2xx, JSON вида `{"account":{"token":"…"},"message":"Logged In","status":true}`) SHALL извлекать непустое строковое поле `account.token`.

#### Scenario: Успешный логин
- **WHEN** сервер отвечает 200 и `{"account":{"token":"abc"},"message":"Logged In","status":true}`
- **THEN** клиент возвращает `abc`, а запрос содержит email и пароль в JSON-теле

#### Scenario: Спецсимволы в учётных данных
- **WHEN** пароль содержит кавычки или обратный слэш
- **THEN** тело запроса остаётся корректным JSON

#### Scenario: Ответ в gzip
- **WHEN** сервер отвечает с `Content-Encoding: gzip`
- **THEN** тело распаковывается и разбирается как обычно

### Requirement: Ошибки запроса токена
Система SHALL считать запрос неуспешным и сообщать об этом исключением, если статус не 2xx, ответ не является JSON, поле `account.token` отсутствует или пусто, поле `status` равно `false`, либо истёк таймаут (connect 5 с, request 10 с). Сообщения об ошибках и логи SHALL NOT содержать пароль, токен и тело ответа.

#### Scenario: Неверные учётные данные
- **WHEN** сервер отвечает 401
- **THEN** выбрасывается исключение с кодом статуса

#### Scenario: Нет поля token
- **WHEN** сервер отвечает 200 и `{}` либо `{"account":{}}`
- **THEN** выбрасывается исключение

#### Scenario: Статус false
- **WHEN** сервер отвечает 200 и `{"status":false,"message":"…"}`
- **THEN** выбрасывается исключение

#### Scenario: Сервер не отвечает
- **WHEN** ответ не получен за таймаут запроса
- **THEN** выбрасывается исключение
