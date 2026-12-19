## Context

Сейчас Dockerfile двухстадийный: стадия `build` (`maven:3-eclipse-temurin-25`) генерирует `toolchains.xml`, кэширует зависимости и собирает jar; runtime — `eclipse-temurin:17-jre`. Jar можно собрать на хосте/в CI, поэтому сборка внутри образа избыточна.

## Goals / Non-Goals

**Goals:**
- Dockerfile из одной стадии: базовый образ JDK 25, копирование jar и `server.pem`.
- Сохранить пользователя, порт, переменные окружения.

**Non-Goals:**
- Менять `pom.xml`, `maven.compiler.release` (остаётся 17) или код приложения.
- Автоматизировать `mvn package` (CI/скрипты вне объёма).

## Decisions

- **Базовый образ `eclipse-temurin:25-jdk`** — по требованию использовать JDK 25. JRE-вариант не выбран, чтобы точно соответствовать запросу; цена — больший размер образа.
- **Одна стадия, без `ARG`/мультистейджа**: `COPY target/mqtt-politech-exporter-1.0.0.jar /app/app.jar`. Имя jar фиксировано, как и раньше.
- **`.dockerignore`**: удалить строку `target`, иначе `COPY` не найдёт jar. Остальные исключения остаются.
- **Остальное без изменений**: `groupadd/useradd` uid 10001, `ENV` (`TRUST_PEM`, `MaxRAMPercentage`), `EXPOSE 9400`, `ENTRYPOINT`.

## Risks / Trade-offs

- Образ нельзя собрать без предварительного `mvn package` → зафиксировать в README и спеке; ошибка `COPY` явно указывает на отсутствие jar.
- Устаревший jar в `target/` попадёт в образ → в README указать `mvn clean package`.
- Больший размер образа из-за JDK → принято осознанно.
