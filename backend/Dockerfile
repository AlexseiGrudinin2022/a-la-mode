FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY pom.xml .
COPY config config
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp dependency:go-offline
COPY build-tools/ClimateGrid.java build-tools/
COPY src/main/resources/climate src/main/resources/climate
RUN java build-tools/ClimateGrid.java
COPY build-tools/prepare-models.sh build-tools/
COPY models models
RUN sh build-tools/prepare-models.sh
COPY src src
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp clean verify

# В публикуемом образе нет данных WorldClim и весов моделей.
FROM build AS registry-build
RUN javac -d /classes build-tools/ClimateGrid.java \
    && mv src/main/resources/climate/monthly.bin.gz /tmp/monthly.bin.gz
RUN --mount=type=cache,target=/root/.m2 mvn -o -B -ntp -P'!prepare-climate' -DskipTests clean package \
    && jar tf target/wardrobe.jar > /tmp/entries \
    && ! grep -E 'monthly\.bin\.gz|\.onnx$' /tmp/entries

FROM eclipse-temurin:21-jre AS registry
WORKDIR /app
RUN mkdir -p models src/main/resources && chown -R 10001:0 models src
COPY --from=registry-build /workspace/target/wardrobe.jar ./
COPY --from=registry-build /classes/ /app/classes/
COPY build-tools/prepare-models.sh build-tools/start-registry.sh ./build-tools/
COPY models/models.lock ./models.lock
COPY models/LICENSE-*.txt ./licenses/
USER 10001
ENTRYPOINT ["sh", "build-tools/start-registry.sh"]

FROM eclipse-temurin:21-jre AS local
WORKDIR /app
COPY --from=build /workspace/target/wardrobe.jar .
COPY --from=build /workspace/models models
USER 10001
ENTRYPOINT ["java","-XX:MaxRAMPercentage=55","-Djava.awt.headless=true","-jar","wardrobe.jar"]
