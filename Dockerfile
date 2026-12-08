FROM maven:3.9.11-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml ./
COPY src/main src/main
RUN mvn -B -ntp -DskipTests package

FROM eclipse-temurin:21-jre-jammy
RUN apt-get update && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --gid 10001 sgdts && useradd --uid 10001 --gid 10001 sgdts
WORKDIR /app
COPY --from=build /build/target/sgdts-*.jar /app/sgdts.jar
USER 10001:10001
ENV SPRING_PROFILES_ACTIVE=prod
# Leave room for native memory while compiling repository queries on the 512 MiB instance.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=55 -XX:+UseSerialGC -XX:ActiveProcessorCount=2 -XX:TieredStopAtLevel=1 -Xss512k"
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=90s \
    CMD curl --fail --silent --max-time 4 "http://127.0.0.1:${PORT:-8080}/actuator/health/liveness" || exit 1
ENTRYPOINT ["java", "-jar", "/app/sgdts.jar"]
