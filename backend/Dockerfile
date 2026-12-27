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

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /workspace/target/wardrobe.jar .
COPY --from=build /workspace/models models
USER 10001
ENTRYPOINT ["java","-XX:MaxRAMPercentage=55","-Djava.awt.headless=true","-jar","wardrobe.jar"]
