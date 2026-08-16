# Blockchain Platform — Core API + AI Orchestrator

A multi-service blockchain platform (part of a larger blockchain spec) with two
Kotlin/Ktor services that integrate over REST/JSON:

- **Service Core API** (`core-api`) — an in-memory proof-of-work blockchain with
  mining, transactions, balances, chain validation, and an insight endpoint that
  delegates analysis to the AI Orchestrator.
- **Service AI Orchestrator** (`ai-orchestrator`) — an LLM-backed agent that
  analyses a chain snapshot and returns structured insights (sentiment, risk
  flags, recommendations) plus a transparent reasoning trace.
- **shared** — DTOs and the typed `AiOrchestratorClient` that is the single
  integration point between the two services.
- **e2e** — end-to-end tests that run both services on real ports.

## Architecture

```
                REST/JSON (AiOrchestratorClient)
  Core API  ───────────────────────────────────►  AI Orchestrator
  (Ktor)                                               │
   │                                                   ▼
   │ blockchain engine                            InsightAgent
   │ (PoW, tx, mining)                                 │
   ▼                                                    ▼
  /v1/chain, /v1/mine,                          LlmProvider (Stub /
  /v1/transactions, /v1/balance,                OpenAI / Anthropic)
  /v1/chain/validate, /v1/insights
```

The Core API never reaches into the orchestrator's internals — it goes through
`AiOrchestratorClient` (`POST /v1/insights`), so the contract between the
services is a single, typed boundary.

## Build & run

Requirements: JDK 21, Gradle (wrapper included).

```bash
# Build everything + run all tests
./gradlew clean build

# Start the AI Orchestrator (default :8081)
./gradlew :ai-orchestrator:run

# In another shell, start the Core API (default :8080)
./gradlew :core-api:run
```

Configuration is via environment variables:

| Service          | Var                       | Default                  |
|------------------|---------------------------|--------------------------|
| Core API         | `CORE_API_PORT`           | `8080`                   |
|                  | `CORE_API_DIFFICULTY`     | `2`                      |
|                  | `CORE_API_MINING_REWARD`  | `50`                     |
|                  | `AI_ORCHESTRATOR_URL`     | `http://localhost:8081`  |
| AI Orchestrator  | `AI_ORCHESTRATOR_PORT`    | `8081`                   |
|                  | `LLM_PROVIDER`            | `stub`                   |
|                  | `OPENAI_API_KEY`          | (unused by stub)         |
|                  | `ANTHROPIC_API_KEY`       | (unused by stub)         |

## API

### Core API

| Method | Path                     | Body / Params                       | Description                          |
|--------|--------------------------|-------------------------------------|--------------------------------------|
| GET    | `/v1/chain`              | —                                   | Full chain + pending tx snapshot     |
| GET    | `/v1/chain/validate`     | —                                   | Validates PoW + linkage              |
| GET    | `/v1/balance/{address}`  | —                                   | Balance of an address                |
| POST   | `/v1/transactions`       | `CreateTransactionRequest`          | Adds a pending transaction           |
| POST   | `/v1/mine`               | `MineRequest`                       | Mines pending tx into a new block    |
| POST   | `/v1/insights`           | —                                   | Calls AI Orchestrator, returns insight |

### AI Orchestrator

| Method | Path                   | Body                | Description                          |
|--------|------------------------|---------------------|--------------------------------------|
| POST   | `/v1/insights`         | `InsightRequest`    | Structured insight response          |
| POST   | `/v1/insights/trace`   | `InsightRequest`    | Insight + agent reasoning trace      |

## LLM providers

`LlmProvider` is the abstraction over the model. `StubLlmProvider` is a
deterministic, offline implementation so the whole integration is testable
without API keys. To use a real provider, implement `LlmProvider` and wire it in
`llmProvider(...)` (`ai-orchestrator/config/AiOrchestratorModule.kt`); callers
do not change.

## Testing

- **Contract tests** (per service, in-process Ktor test host):
  `core-api` (5), `ai-orchestrator` (3).
- **Integration tests** (`CrossServiceIntegrationTest`, 4): both services run,
  real HTTP between Core API and AI Orchestrator, including the error path
  (orchestrator unreachable → 502) and concurrency.
- **E2E tests** (`EndToEndTest`, 3): both services on real ports, full user
  flows spanning mining → transfer → mining → validation → insight.

Run the full suite:

```bash
./gradlew test
```

## Scope / non-goals

This is a self-contained reference implementation of the integration and
testing phase of the blockchain spec: the signatures are simplified (not real
ECDSA), the chain is in-process (no P2P/persistence), and the LLM is the
deterministic stub. Real cryptography, peer-to-peer, persistence, and live LLM
providers are intentionally out of scope for this phase.
