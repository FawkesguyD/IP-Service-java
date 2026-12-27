FROM docker.io/library/maven:3.9.9-eclipse-temurin-21-alpine AS build
WORKDIR /build
COPY pom.xml .
COPY src/ src/
ARG SKIP_TESTS=false
RUN mvn -B -ntp verify -DskipTests="$SKIP_TESTS"

FROM docker.io/library/eclipse-temurin:21-jre-alpine AS runtime
LABEL org.opencontainers.image.source="https://github.com/FawkesguyD/IP-Service-java"
WORKDIR /app
COPY --from=build /build/target/ip-service.jar /app/ip-service.jar
USER 65532:65532
EXPOSE 8000
ENTRYPOINT ["java", "-jar", "/app/ip-service.jar"]
