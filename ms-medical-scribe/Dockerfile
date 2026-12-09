FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY pom.xml ./pom.xml
COPY src ./src
RUN mvn -B -ntp -Dmaven.test.skip=true package

FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system --uid 10001 appuser
COPY --from=build /workspace/target/ms-medical-scribe-0.0.1-SNAPSHOT.jar ./app.jar
USER 10001
EXPOSE 8015
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
