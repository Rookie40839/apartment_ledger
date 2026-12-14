# DP1: multi-stage build. Images are pinned by digest (multi-arch index: amd64 and arm64, so the
# same file builds for the Graviton host). To update, run `docker buildx imagetools inspect <tag>`
# and replace the digest.

# eclipse-temurin:21-jdk-alpine
FROM eclipse-temurin:21-jdk-alpine@sha256:c07bb82e004a166b5d3d63b84ad70e2e822f228505e2e0c0b8dfdc2890d22f13 AS builder
WORKDIR /app
COPY .mvn/ .mvn
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -B -q dependency:go-offline

COPY src ./src
RUN ./mvnw -B -q clean package -DskipTests

# eclipse-temurin:21-jre-alpine
FROM eclipse-temurin:21-jre-alpine@sha256:5d7689f47d670aca766b9503a70bccc2d73b4eb9221ae8f714ae958313c4ce70
# A fixed, unprivileged user. The app needs no root and writes nothing to disk.
RUN addgroup -S -g 10001 app && adduser -S -D -H -u 10001 -G app app
WORKDIR /app
COPY --from=builder --chown=10001:10001 /app/target/*.jar app.jar
USER 10001:10001

# Size the heap from the container's memory limit, and restart (via Compose) rather than limp on
# after running out of memory.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
EXPOSE 8080

# Readiness covers the database and Redis. busybox wget is in the alpine image, so no curl install.
HEALTHCHECK --interval=15s --timeout=5s --start-period=120s --retries=4 \
  CMD wget -q -O - http://127.0.0.1:8080/actuator/health/readiness | grep -q '"status":"UP"' || exit 1

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
