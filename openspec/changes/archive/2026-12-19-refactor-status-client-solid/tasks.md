## 1. Подготовка

- [x] 1.1 Запустить `mvn verify` и зафиксировать, что текущие тесты зелёные (базовая линия)
- [x] 1.2 Создать пакет `ru.politech.pump.mqtt` для кода, знающего про HiveMQ/TLS

## 2. Чистые компоненты без зависимостей от MQTT

- [x] 2.1 `ReconnectPolicy` (интерфейс) + `ExponentialBackoffPolicy` (1,2,4,8,16,30; `nextDelaySec()`, `reset()`) и юнит-тест последовательности/сброса
- [x] 2.2 `AuthFailureDetector.isAuthRejected(cause, wasConnected)` — перенос логики из `StatusClient` и юнит-тесты (BAD_USER_NAME_OR_PASSWORD, NOT_AUTHORIZED, «decoding CONNACK» до/после соединения, иные причины)
- [x] 2.3 `TlsTrustFactory.fromPem(path)` — перенос `trustManagerFactory` и тест на PEM с несколькими сертификатами
- [x] 2.4 `SessionTracker` (время подключения, счётчик status, lastActivity, lastStatus/lastFreq по устройствам, сводка сессии для лога «Сессия закончилась») с `LongSupplier clock` и юнит-тесты

## 3. Токен

- [x] 3.1 Интерфейс `TokenProvider` (`currentToken()`, `markAuthRejected()`, `refreshIfNeeded()`)
- [x] 3.2 `RefreshingTokenProvider` (на базе `TokenClient`; сохраняет прежний токен и флаг при ошибке, обрабатывает `InterruptedException`) и `StaticTokenProvider` (обновление отключено, пишет предупреждение при отказе)
- [x] 3.3 Юнит-тесты провайдеров (успех, ошибка получения — повтор при следующем отказе, обновление не настроено)

## 4. MQTT-граница

- [x] 4.1 Интерфейс слушателя событий сессии (`onConnected(clientId)`, `onDisconnected(clientId, ctx)`) и интерфейс `MqttClientFactory.create(clientId, listener, publishHandler)`
- [x] 4.2 `HiveMqClientFactory`: MQTT 3.1.1, host/port, SSL (дефолт или `TrustManagerFactory`), listeners, глобальный publish-обработчик; connect с keepAlive 15, cleanSession, simpleAuth с токеном из `TokenProvider`
- [x] 4.3 `StatusMessageHandler`: разбор топика и JSON, метрики, `SessionTracker`, ошибки разбора — перенос `onPublish` без изменения текстов логов
- [x] 4.4 `FreqCommandSender`: формирование payload/топика, публикация QoS 1, отметка `lastFreq`, логирование результата
- [x] 4.5 Юнит-тесты `StatusMessageHandler` и `FreqCommandSender` (валидный status, чужой топик, короткий топик, битый JSON, формат команды)

## 5. Оркестратор и watchdog

- [x] 5.1 Узкий интерфейс `SessionHealth` для watchdog (`state()`, `hasReconnectScheduled()`, `requestReconnect()`, `forceDisconnect()`)
- [x] 5.2 `Watchdog` (`check()`): DISCONNECTED без реконнекта, тишина > `statusTimeoutSec`, повтор freq через 3×freq; расписание каждые 5 с
- [x] 5.3 Переписать `StatusClient` как оркестратор: connect/subscribe, `onConnected`/`onDisconnected` с отбрасыванием событий устаревших клиентов, `scheduleReconnect` (один запланированный, `ReconnectPolicy`, `TokenProvider.refreshIfNeeded` до создания клиента), `start`/`stop`; удалить package-private поля «для тестов»
- [x] 5.4 Внедрение всех зависимостей через конструктор; убрать создание `Executors`/`ObjectMapper`/`MqttClient.builder()` из `StatusClient`

## 6. Composition root

- [x] 6.1 `Main`: собрать граф (`TokenProvider`, `ReconnectPolicy`, `SessionTracker`, `MqttClientFactory`, `StatusMessageHandler`, `FreqCommandSender`, `Watchdog`, `StatusClient`), без изменения поведения запуска/остановки

## 7. Тесты и проверка

- [x] 7.1 Перенести сценарии `StatusClientTest` (OnConnected, OnDisconnected, Reconnect, Watchdog, обновление токена) на новые компоненты и тестовую `MqttClientFactory`, без `spy` и package-private полей
- [x] 7.2 Проверить, что остановка (`stop`) отключает клиент до 5 с и новые реконнекты не планируются
- [x] 7.3 `mvn verify` — все тесты зелёные; shade-jar собирается
- [x] 7.4 Сверить логи и метрики с базовой линией (тексты сообщений не изменились) и обновить документацию по mqtt-клиентам, если в ней упомянуты имена классов
