# syntax=docker/dockerfile:1
# Service AI Orchestrator — multi-stage build.

FROM eclipse-temurin:21-jdk-jammy AS build
WORKDIR /workspace
COPY settings.gradle.kts build.gradle.kts gradle.properties gradlew ./
COPY gradle ./gradle
COPY shared ./shared
COPY core-api ./core-api
COPY ai-orchestrator ./ai-orchestrator
RUN chmod +x ./gradlew && ./gradlew :ai-orchestrator:installDist --no-daemon

FROM eclipse-temurin:21-jre-jammy AS runtime
WORKDIR /app
COPY --from=build /workspace/ai-orchestrator/build/install/ai-orchestrator/ ./
ENV AI_ORCHESTRATOR_PORT=8081 \
    LLM_PROVIDER=stub
EXPOSE 8081
HEALTHCHECK --interval=15s --timeout=3s --retries=5 --start-period=10s \
    CMD wget -qO- http://localhost:8081/health || exit 1
ENTRYPOINT ["bin/ai-orchestrator"]
