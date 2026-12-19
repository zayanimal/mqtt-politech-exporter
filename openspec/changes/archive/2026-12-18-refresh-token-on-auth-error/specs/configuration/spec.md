## ADDED Requirements

### Requirement: Параметры обновления токена
Система SHALL читать из окружения параметры обновления токена: `AUTH_URL` (по умолчанию `https://auth.politeh-controller.ru/api/user/login`), `AUTH_EMAIL` и `AUTH_PASSWORD` (необязательные). Обновление токена SHALL быть включено только если заданы и `AUTH_EMAIL`, и `AUTH_PASSWORD`.

#### Scenario: Учётные данные заданы
- **WHEN** заданы `AUTH_EMAIL` и `AUTH_PASSWORD`
- **THEN** при отказе авторизации выполняется запрос нового токена

#### Scenario: Учётные данные не заданы
- **WHEN** `AUTH_EMAIL` или `AUTH_PASSWORD` не заданы
- **THEN** запуск не завершается ошибкой, обновление токена отключено

#### Scenario: Значение по умолчанию
- **WHEN** `AUTH_URL` не задан
- **THEN** используется `https://auth.politeh-controller.ru/api/user/login`
