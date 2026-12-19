## MODIFIED Requirements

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
