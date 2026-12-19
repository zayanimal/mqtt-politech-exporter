## Why

Dockerfile сейчас содержит multi-stage сборку (Maven + JDK 25, toolchains.xml, go-offline), хотя jar можно собрать вне Docker. Это усложняет файл и замедляет сборку образа. Нужен простой Dockerfile, который только упаковывает готовый jar.

## What Changes

- Dockerfile: удалить стадию `build` (Maven, `toolchains.xml`, `dependency:go-offline`, `mvn package`).
- Базовый образ — `eclipse-temurin:25-jdk` (JDK 25 вместо JRE 17); jar копируется из `target/mqtt-politech-exporter-1.0.0.jar` в `/app/app.jar`.
- `.dockerignore`: убрать `target`, иначе jar не попадёт в контекст сборки.
- README: описать порядок «`mvn package` → `docker build`».
- **BREAKING**: `docker build` из чистого клона больше не работает — перед ним нужно собрать jar (`mvn package`) на хосте с JDK 25 и Maven.
- Без изменений: пользователь `app` (uid 10001), порт 9400, `/app/server.pem`, переменные окружения.

## Capabilities

### New Capabilities

### Modified Capabilities
- `container-image`: требования «Воспроизводимая сборка образа» (теперь нужен предварительно собранный jar) и «Компактный и безопасный runtime» (JDK 25 вместо JRE 17, исходников и Maven в образе по-прежнему нет).

## Impact

- `Dockerfile`, `.dockerignore`, `README.md` (раздел Docker), `openspec/specs/container-image/spec.md`.
- Размер образа вырастет (JDK вместо JRE); код приложения и `pom.xml` не меняются (байткод по-прежнему release 17, работает на JDK 25).
- CI/локальный процесс сборки: добавляется шаг `mvn package` перед `docker build`.
