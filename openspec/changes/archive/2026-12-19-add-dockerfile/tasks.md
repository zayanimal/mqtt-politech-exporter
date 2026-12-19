## 1. Подготовка

- [x] 1.1 Проверить доступность тегов базовых образов (Maven + JDK 25, JRE 17 alpine)
- [x] 1.2 Создать `.dockerignore` (`target`, `.git`, `.idea`, `openspec`, `docs`, `*.log`)

## 2. Dockerfile

- [x] 2.1 Стадия `build`: настройка `toolchains.xml` для JDK 25, кэширование зависимостей (`pom.xml` → `dependency:go-offline`), сборка `mvn -B -DskipTests package`
- [x] 2.2 Стадия runtime: JRE 17, пользователь `app`, копирование jar как `/app/app.jar` и `server.pem`
- [x] 2.3 `ENV MQTT_TRUST_PEM=/app/server.pem`, `JAVA_TOOL_OPTIONS`, `EXPOSE 9400`, `ENTRYPOINT`

## 3. Проверка

- [x] 3.1 `docker build` проходит из чистого клона
- [x] 3.2 Запуск без `MQTT_PASSWORD` завершается понятной ошибкой
- [x] 3.3 Запуск с переменными: `/metrics` на порту 9400 отвечает, процесс не root

## 4. Документация

- [x] 4.1 Добавить в `README.md` раздел о сборке и запуске контейнера (`docker build`, `docker run -e ... -p 9400:9400`, подмена сертификата)
