# syntax=docker/dockerfile:1
# Service Core API — multi-stage build.
# Stage 1 builds the distributable (application plugin installDist) with Gradle.
# Stage 2 copies only the runtime distro into a slim JRE image.

FROM eclipse-temurin:21-jdk-jammy AS build
WORKDIR /workspace
COPY settings.gradle.kts build.gradle.kts gradle.properties gradlew ./
COPY gradle ./gradle
COPY shared ./shared
COPY core-api ./core-api
COPY ai-orchestrator ./ai-orchestrator
RUN chmod +x ./gradlew && ./gradlew :core-api:installDist --no-daemon

FROM eclipse-temurin:21-jre-jammy AS runtime
WORKDIR /app
COPY --from=build /workspace/core-api/build/install/core-api/ ./
ENV CORE_API_PORT=8080 \
    AI_ORCHESTRATOR_URL=http://ai-orchestrator:8081
EXPOSE 8080
HEALTHCHECK --interval=15s --timeout=3s --retries=5 --start-period=10s \
    CMD wget -qO- http://localhost:8080/health || exit 1
ENTRYPOINT ["bin/core-api"]
