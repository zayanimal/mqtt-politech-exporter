# syntax=docker/dockerfile:1

# ---- build: Maven + JDK 25 (нужен toolchain из pom.xml), байткод release 17 ----
FROM maven:3-eclipse-temurin-25 AS build
WORKDIR /build

# toolchains.xml указывает на JDK 25 образа, pom.xml не меняется
RUN mkdir -p /root/.m2 && printf '%s\n' \
    '<toolchains><toolchain><type>jdk</type><provides><version>25</version></provides>' \
    "<configuration><jdkHome>${JAVA_HOME}</jdkHome></configuration></toolchain></toolchains>" \
    > /root/.m2/toolchains.xml

# слой зависимостей кэшируется, пока не изменился pom.xml
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B -DskipTests package

# ---- runtime: только JRE 17 и jar ----
FROM eclipse-temurin:17-jre
RUN groupadd -g 10001 app && useradd -u 10001 -g app -M -s /usr/sbin/nologin app
WORKDIR /app

COPY --from=build /build/target/mqtt-politech-exporter-1.0.0.jar /app/app.jar
COPY server.pem /app/server.pem

ENV POLITECH_EXPORTER_MQTT_TRUST_PEM=/app/server.pem \
    JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=75

USER app
EXPOSE 9400
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
