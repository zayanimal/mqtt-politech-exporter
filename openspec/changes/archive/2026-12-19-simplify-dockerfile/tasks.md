## 1. Dockerfile

- [x] 1.1 Переписать `Dockerfile`: одна стадия `FROM eclipse-temurin:25-jdk`, убрать стадию `build`, `toolchains.xml`, Maven-команды
- [x] 1.2 Копировать `target/mqtt-politech-exporter-1.0.0.jar` в `/app/app.jar` и `server.pem` в `/app/server.pem`; сохранить пользователя `app` (10001), `ENV`, `EXPOSE 9400`, `ENTRYPOINT`

## 2. Контекст сборки и документация

- [x] 2.1 Убрать `target` из `.dockerignore`
- [x] 2.2 Обновить раздел Docker в `README.md`: `mvn clean package` перед `docker build`, требования JDK 25 и Maven на хосте

## 3. Проверка

- [x] 3.1 `mvn clean package`, затем `docker build -t mqtt-politech-exporter .` проходит успешно
- [x] 3.2 Контейнер запускается от не-root, `java -version` показывает 25, `/metrics` отвечает на порту 9400
