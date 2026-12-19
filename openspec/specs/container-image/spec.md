# container-image Specification

## Purpose
Docker-образ экспортера: сборка, запуск, пользователь, порт, доверенный сертификат.

## Requirements

### Requirement: Воспроизводимая сборка образа
Система SHALL собираться в Docker-образ командой `docker build .` из клона репозитория, в котором предварительно собран jar (`mvn package`); сам Dockerfile SHALL NOT выполнять сборку проекта, а только копировать jar из `target/`.

#### Scenario: Сборка из готового jar
- **WHEN** выполнен `mvn package` и затем `docker build -t mqtt-politech-exporter .`
- **THEN** сборка завершается успешно и образ содержит fat jar приложения

#### Scenario: Jar не собран
- **WHEN** `docker build .` запущен без `target/mqtt-politech-exporter-1.0.0.jar`
- **THEN** сборка завершается ошибкой копирования jar

### Requirement: Компактный и безопасный runtime
Образ SHALL основываться на JDK 25 (`eclipse-temurin:25-jdk`) и содержать только jar приложения и сертификат, а процесс SHALL запускаться от непривилегированного пользователя.

#### Scenario: Пользователь процесса
- **WHEN** контейнер запущен
- **THEN** процесс выполняется не от root

#### Scenario: Отсутствие инструментов сборки
- **WHEN** проверяется содержимое образа
- **THEN** в нём нет Maven и исходников

#### Scenario: Версия Java
- **WHEN** в контейнере выполняется `java -version`
- **THEN** используется JDK 25

### Requirement: Конфигурация через окружение
Контейнер SHALL получать все настройки через переменные окружения; секреты (`POLITECH_EXPORTER_MQTT_PASSWORD`, `POLITECH_EXPORTER_MQTT_USER_UUID`, `POLITECH_EXPORTER_AUTH_EMAIL`, `POLITECH_EXPORTER_AUTH_PASSWORD`) SHALL NOT встраиваться в образ.

#### Scenario: Обязательные переменные не заданы
- **WHEN** контейнер запущен без `POLITECH_EXPORTER_MQTT_PASSWORD`
- **THEN** приложение завершается с ошибкой, называющей переменную

#### Scenario: Запуск с переменными
- **WHEN** контейнер запущен с `-e POLITECH_EXPORTER_MQTT_USER_UUID=... -e POLITECH_EXPORTER_MQTT_PASSWORD=...`
- **THEN** приложение подключается к брокеру и отдаёт `/metrics`

### Requirement: Доступ к метрикам и доверенный сертификат
Образ SHALL объявлять порт `9400` и SHALL содержать сертификат брокера по пути `/app/server.pem`, заданному значением `POLITECH_EXPORTER_MQTT_TRUST_PEM` по умолчанию; значение SHALL переопределяться окружением.

#### Scenario: Публикация порта
- **WHEN** контейнер запущен с `-p 9400:9400`
- **THEN** `GET http://localhost:9400/metrics` возвращает метрики

#### Scenario: Подмена сертификата
- **WHEN** смонтирован другой PEM и задан `POLITECH_EXPORTER_MQTT_TRUST_PEM` на его путь
- **THEN** приложение использует его вместо встроенного
