# Operations: Deployment, Monitoring & Maintenance

This runbook covers deploying the blockchain platform, monitoring it in
production, and performing routine maintenance and bug fixes.

## 1. Production deployment

### Option A — Docker Compose (single host)

The simplest production-like deployment runs both services as containers with a
shared network, dependency-ordered startup, and healthchecks.

```bash
docker compose build
docker compose up -d            # starts ai-orchestrator, then core-api once healthy
docker compose ps              # verify both are up/healthy
docker compose logs -f core-api
docker compose down            # teardown
```

Environment is configured via `docker-compose.yml`:

| Service          | Var                       | Default                          |
|------------------|---------------------------|----------------------------------|
| Core API         | `CORE_API_PORT`           | `8080`                           |
|                  | `CORE_API_DIFFICULTY`     | `2`                              |
|                  | `CORE_API_MINING_REWARD`  | `50`                             |
|                  | `AI_ORCHESTRATOR_URL`     | `http://ai-orchestrator:8081`    |
| AI Orchestrator  | `AI_ORCHESTRATOR_PORT`    | `8081`                           |
|                  | `LLM_PROVIDER`            | `stub`                           |

### Option B — Prebuilt images from GHCR

The CI/CD pipeline publishes images to the GitHub Container Registry on every
push to `main` and on `v*` tags:

```bash
docker pull ghcr.io/<owner>/blockchain-core-api:latest
docker pull ghcr.io/<owner>/blockchain-ai-orchestrator:latest
```

Override the `image:` lines in `docker-compose.yml` to use these, or run them
with your orchestrator (Kubernetes, Nomad, etc.).

### CI/CD pipeline (`.github/workflows/build-and-test.yml`)

1. **build-test** — on every push/PR: `./gradlew clean build` (JDK 21), uploads
   test results as an artifact.
2. **build-images** — on `main` and `v*` tags: builds multi-stage Docker images
   and pushes them to GHCR (tagged with the short SHA or the git tag, plus
   `latest`).
3. **deploy-smoke** — on `main` and `v*` tags: pulls the fresh images, runs
   `docker compose up --wait`, and smoke-tests `/health`, `/v1/chain`, and
   `/v1/insights` before reporting success.

To release a production version: tag `git tag v0.2.0 && git push --tags`; the
pipeline builds, publishes, and smoke-tests the `v0.2.0` images.

## 2. Monitoring

### Health & readiness endpoints

| Endpoint        | Service          | Meaning                                         |
|-----------------|------------------|-------------------------------------------------|
| `GET /health`   | both             | Liveness — process is up. Always 200 + `UP`.      |
| `GET /ready`    | core-api         | Readiness — orchestrator dependency reachable.   |
| `GET /ready`    | ai-orchestrator  | Readiness — always `UP` (no external deps).      |

Core API `/ready` returns **503** when the AI Orchestrator is unreachable, so a
load balancer can drain traffic to Core API without removing it entirely.

### Healthchecks

Both containers define a Docker `HEALTHCHECK` hitting `/health` (15s interval,
3s timeout, 5 retries, 10s start period). `docker compose ps` shows health
status; `docker compose up -d --wait` blocks until both are healthy.

### Logs

Both services use structured `CallLogging` (SLF4J/Logback). Follow logs with:

```bash
docker compose logs -f core-api ai-orchestrator
```

Each HTTP request is logged with method, path, status, and duration — this is
the primary signal for latency and error-rate monitoring.

### Metrics (SLO candidates to wire into Prometheus/Grafana)

- **request rate / latency** — from `CallLogging` access lines (p50/p95/p99).
- **error rate** — count of non-2xx access lines, especially
  `/v1/insights` 502 (`AI_ORCHESTRATOR_UNREACHABLE`).
- **availability** — `/health` and `/ready` up ratio.
- **chain health** — `GET /v1/chain/validate` should always report `valid=true`.

## 3. Maintenance & bug fixes

### Routine checks

```bash
# chain integrity
curl -s http://localhost:8080/v1/chain/validate | jq
# core-api dependency on orchestrator
curl -s http://localhost:8080/ready   | jq
curl -s http://localhost:8081/health | jq
```

### Common issues & fixes

| Symptom | Likely cause | Fix |
|---|---|---|
| Core API `/ready` 503 | AI Orchestrator down/unreachable | `docker compose restart ai-orchestrator`; check its `/health` and logs |
| `/v1/insights` 502 | orchestrator returned error or connection refused | orchestrator logs; verify `AI_ORCHESTRATOR_URL`, `LLM_PROVIDER` |
| `/v1/transactions` 422 | insufficient sender balance | fund the sender via `POST /v1/mine` first |
| `validate` reports invalid chain | (should not happen in single-node) | restart preserves only in-memory state; redeploy from a known-good image |

### Updating a running deployment

```bash
git pull
docker compose build
docker compose up -d --wait      # rolling recreate with healthgate
```

Because the chain is in-memory, restarting a container resets its chain. For a
durable chain, persistence (out of scope for this phase) would be added to the
`Blockchain` engine.
