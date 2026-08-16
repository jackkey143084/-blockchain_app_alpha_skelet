# AGENTS.md — repository memory

## Project: Blockchain Platform (Core API + AI Orchestrator)

Multi-module Gradle (Kotlin/Ktor) project. Part of a larger blockchain spec.

### Modules
- `shared` — DTOs (`blockchain.shared.model.*`) + typed `AiOrchestratorClient`
  (the single integration boundary between the two services).
- `core-api` — Ktor blockchain engine (PoW, tx, mining, balance, validate) +
  `/v1/insights` route that calls the orchestrator via `AiOrchestratorClient`.
- `ai-orchestrator` — Ktor `InsightAgent` over an `LlmProvider` abstraction.
  `StubLlmProvider` is the deterministic offline provider used in tests.
- `e2e` — both services on real ports, full flows.

### Toolchain (environment-specific, discovered during build)
- Container is Debian 13 (trixie); **no JDK by default**.
  - Install: `sudo apt-get install -y openjdk-21-jdk-headless` (trixie ships JDK 21, NOT 17).
  - Gradle is NOT installed; downloaded to `/opt/gradle-8.10.2`. Use:
    `export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 PATH="/opt/gradle-8.10.2/bin:$PATH"`
- Kotlin toolchain is set to **21** (in root `build.gradle.kts`) to match the installed JDK.
- Gradle wrapper (`./gradlew`) is generated; use it for all builds.

### Build / test
- Full: `./gradlew clean build`
- Tests only: `./gradlew test`
- All 15 tests pass (5 core-api contract + 3 orchestrator contract + 4 integration + 3 e2e).

### Key conventions / gotchas
- Ktor 2.3.12: the CallLogging package is misspelled `io.ktor.server.plugins.callloging`
  (NOT `calllogging`). Server ContentNegotiation = `io.ktor.server.plugins.contentnegotiation`,
  client = `io.ktor.client.plugins.contentnegotiation`.
- In `testApplication`, the test HTTP client is configured via `createClient { ... }`
  (a method), NOT `client { ... }`. The bare `client` is a property (the default client).
  Always install `ContentNegotiation { json(...) }` on the test client or `.body<T>()`
  throws `NoTransformationFoundException`.
- Kotlin test assertions (`kotlin.test.*`) are NOT on the classpath unless
  `kotlin-test` is a dependency. Use JUnit Jupiter `org.junit.jupiter.api.Assertions.*` instead.
- `AiOrchestratorClient` owns its HttpClient by default but accepts an injected one
  (used by tests to share/inspect the engine). Close it on shutdown.
- `InsightAgent.requestId` uses an AtomicLong counter so concurrent requests get unique ids.
- E2E tests share a single running instance of each service; assert RELATIVE deltas
  (capture start height/index) not absolute block indices, because test order is not fixed.
- The blockchain uses a simplified signature model (sha256 of canonical payload), NOT
  real ECDSA. `COINBASE` sender bypasses the balance check (mining reward).

### Integration contract (the single boundary between services)
- Core API → AI Orchestrator: `POST /v1/insights` with `InsightRequest` → `InsightResponse`.
- Error mapping in Core API `/v1/insights` route: `AiOrchestratorException` (4xx→400, else 502);
  generic connection failure → 502 `AI_ORCHESTRATOR_UNREACHABLE`.
