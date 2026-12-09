FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
COPY src ./src
# -Dmaven.test.skip=true: tests are not compiled and the "tests" profile (test-only dependencies) is off,
# so only what the application needs is downloaded. The Maven cache is kept between builds.
RUN --mount=type=cache,target=/root/.m2 mvn -q -B -Dmaven.test.skip=true package

FROM eclipse-temurin:21-jre
RUN apt-get update && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && useradd -r -u 1001 s2
USER s2
WORKDIR /app
COPY --from=build /build/target/*.jar /app/app.jar
EXPOSE 8010
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
