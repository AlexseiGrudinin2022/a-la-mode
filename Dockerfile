# syntax=docker/dockerfile:1.19
FROM maven:3.9-eclipse-temurin-21 AS models
WORKDIR /work
COPY services/ai-service/build-tools/prepare-models.sh build-tools/
COPY services/ai-service/models models
RUN sh build-tools/prepare-models.sh

FROM maven:3.9-eclipse-temurin-21 AS shared
WORKDIR /work
COPY service-dependencies service-dependencies
# Устанавливаем библиотеки в изолированный Maven-репозиторий этого слоя.
RUN mkdir -p .mvn && mvn -B -ntp -f service-dependencies/pom.xml clean install

FROM shared AS build
COPY services/weather-service/build-tools/ClimateGrid.java services/weather-service/build-tools/
COPY services/weather-service/src/main/resources/climate services/weather-service/src/main/resources/climate/
# Одиночная сборка другого сервиса обходится без загрузки WorldClim.
ARG SERVICE_MODULES
RUN case ",$SERVICE_MODULES," in \
      ,,|*,services/weather-service,*) cd services/weather-service && \
        java build-tools/ClimateGrid.java && javac -d /classes build-tools/ClimateGrid.java ;; \
    esac
COPY pom.xml .
COPY --exclude=**/models services services
# Maven 3.9 сам читает MAVEN_ARGS из окружения шага сборки.
ARG MAVEN_ARGS="clean verify"
# Без -am сервисы используют JAR из shared. По умолчанию собираются все приложения.
RUN modules="${SERVICE_MODULES:-$(printf '%s,' services/*/)}" && mvn -B -ntp -pl "${modules%,}"

FROM eclipse-temurin:21-jre AS runtime
WORKDIR /app
ARG SERVICE
COPY --from=build /work/services/${SERVICE}/target/app.jar .
USER 10001
ENTRYPOINT ["java","-jar","app.jar"]

FROM runtime AS weather
COPY --from=build --chown=10001:0 /work/services/weather-service/src/main/resources/climate/monthly.bin.gz /app/src/main/resources/climate/
RUN test -s src/main/resources/climate/monthly.bin.gz && test -r src/main/resources/climate/monthly.bin.gz
ENTRYPOINT ["java","-cp","src/main/resources:app.jar","org.springframework.boot.loader.launch.JarLauncher"]

FROM runtime AS ai
COPY --from=models /work/models models

FROM runtime AS weather-registry
COPY --from=build /classes/ /app/classes/
USER root
RUN mkdir -p src/main/resources && chown -R 10001:0 src
USER 10001
ENTRYPOINT ["sh","-ec","java -cp classes ru.lookbook.build.ClimateGrid && exec java -cp src/main/resources:app.jar org.springframework.boot.loader.launch.JarLauncher"]

FROM runtime AS ai-registry
USER root
RUN mkdir models && chown 10001:0 models
COPY services/ai-service/models/models.lock .
COPY services/ai-service/models/LICENSE-*.txt licenses/
COPY services/ai-service/build-tools/prepare-models.sh build-tools/
USER 10001
ENTRYPOINT ["sh","-ec","cp models.lock models/ && sh build-tools/prepare-models.sh && exec java -jar app.jar"]
