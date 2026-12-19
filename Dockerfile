# syntax=docker/dockerfile:1

# Образ только упаковывает готовый jar: сначала `mvn clean package`, затем `docker build`.
FROM eclipse-temurin:25-jdk
RUN groupadd -g 10001 app && useradd -u 10001 -g app -M -s /usr/sbin/nologin app
WORKDIR /app

COPY target/mqtt-politech-exporter-1.0.0.jar /app/app.jar
COPY server.pem /app/server.pem

ENV POLITECH_EXPORTER_MQTT_TRUST_PEM=/app/server.pem \
    JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=75

USER app
EXPOSE 9400
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
