## Context

Приложение — fat jar (`maven-shade-plugin`, `Main-Class` в манифесте) `target/mqtt-politech-exporter-1.0.0.jar`. Целевой байткод — Java 17 (`release 17`), но `maven-toolchains-plugin` требует JDK 25 в `toolchains.xml`. Конфигурация — только переменные окружения; HTTP `/metrics` на `METRICS_PORT` (9400). `MQTT_TRUST_PEM` по умолчанию `server.pem` относительно рабочей директории; файл лежит в корне репозитория. `spotless:check` привязан к фазе `verify`, тестов нет.

## Goals / Non-Goals

**Goals:**
- Одна команда `docker build` собирает рабочий образ из чистого клона.
- Малый размер runtime-образа, запуск не от root.
- Слой с зависимостями кэшируется отдельно от исходников.

**Non-Goals:**
- docker-compose, Helm, CI-публикация образа.
- Healthcheck-скрипты и изменения кода приложения.
- Мультиархитектурная сборка.

## Decisions

1. **Многостадийная сборка.** Стадия `build` на `maven:3-eclipse-temurin-25`, runtime на `eclipse-temurin:17-jre`. Альтернатива — собирать jar на хосте и копировать: не воспроизводимо, отвергнуто.
2. **Toolchain.** В стадии build сгенерировать `~/.m2/toolchains.xml` командой `mvn toolchains:generate-jdk-toolchains-xml` (или записать файл вручную с `jdkHome` образа), чтобы не менять `pom.xml`. Альтернатива — править pom под Docker: ломает локальную сборку.
3. **Кэш зависимостей.** Сначала `COPY pom.xml` + `mvn dependency:go-offline`, затем `COPY src`; сборка `mvn -B -DskipTests package` (`spotless` на `verify` не запускается).
4. **Runtime.** Alpine-вариант JRE 17 (`eclipse-temurin:17-jre-alpine`) — меньше размер; пользователь `app` (uid 10001), `WORKDIR /app`, `ENTRYPOINT ["java","-jar","/app/app.jar"]`.
5. **Сертификат.** `COPY server.pem /app/server.pem` и `ENV MQTT_TRUST_PEM=/app/server.pem`. Это публичный сертификат брокера, не секрет. `MQTT_PASSWORD`, `MQTT_USER_UUID`, `AUTH_*` в образ не попадают — только через `-e`/`--env-file`.
6. **JVM-память.** `JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=75` для корректной работы под лимитами контейнера.

## Risks / Trade-offs

- [Образ `maven:*-eclipse-temurin-25` может отсутствовать или называться иначе] → проверить тег при реализации; запасной вариант — `eclipse-temurin:25-jdk` + установка Maven.
- [Alpine (musl) и нативные зависимости] → зависимости чисто Java; проверить запуском, иначе перейти на не-alpine JRE.
- [`server.pem` устареет в образе] → путь переопределяется монтированием файла и `MQTT_TRUST_PEM`.

## Migration Plan

Новые файлы, существующий способ запуска не затрагивается. Откат — удалить `Dockerfile` и `.dockerignore`.

## Open Questions

- Нужен ли `HEALTHCHECK` на `/metrics` (в runtime-образе есть `wget` из busybox)? По умолчанию не добавляем.
