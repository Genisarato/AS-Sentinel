# AS-Sentinel (Architecture & Security Sentinel)

> **Work in progress:** This project is under active development. Its architecture, APIs, and features may change.

Distributed platform for AI-powered architecture and security auditing of codebases and specifications.

## Architecture

- **Core service (`as-sentinel-core`):** Java 21 and Spring Boot 4.1.1. Currently exposes a REST health endpoint and is configured to use PostgreSQL.
- **AI service (`as-sentinel-ai`):** Python, FastAPI, and the Qdrant client. Provides service health checks, architecture-rule vector-store operations, and deterministic Python AST structure analysis.
- **Vector store:** Qdrant, using the `architecture_rules` collection with 384-dimensional cosine-distance vectors.
- **Relational database:** PostgreSQL 16.

```mermaid
flowchart LR
    Client["Client / UI / API consumer"]

    subgraph Docker["Docker Compose"]
        Core["Core<br/>Spring Boot / Java 21<br/>:8080"]
        AI["AI Engine<br/>FastAPI / Python<br/>:8000"]
        Postgres[("PostgreSQL 16<br/>:5432")]
        Qdrant[("Qdrant 1.15.5<br/>:6333 / :6334")]
    end

    Ollama["Ollama on host<br/>qwen2.5-coder:7b<br/>:11434"]

    Client -->|"HTTP"| Core
    Client -->|"HTTP"| AI
    Core <-->|"REST: http://ai:8000"| AI
    Core -->|"JDBC"| Postgres
    AI -->|"Qdrant HTTP API"| Qdrant
    AI -->|"REST: host.docker.internal:11434"| Ollama
```

Docker Compose services communicate over the default compose network. Ollama remains on the host and is accessed from the AI container through `host.docker.internal:11434`.
The Core and AI services share the `repository_workspaces` volume at
`/workspace/repositories`; Core can write repository workspaces and AI mounts
the same files read-only. The AI audit scanner currently supports Python
(`.py`) files and applies configured exclusions to repository-relative paths.

## Architecture Decision Records

Architecture Decision Records (ADRs) document the project's important architectural choices, their context, and their trade-offs. They help keep the implementation aligned with the intended design as the project evolves.

The ADRs are maintained in [`docs/adr/`](docs/adr/). See the [ADR index](docs/adr/README.md) for the complete list. Each record is marked **Accepted** when the decision is reflected in the current design or code, or **Proposed** when it describes planned architecture that has not yet been implemented.

## Prerequisites

- Docker and Docker Compose
- Python 3.10+
- Java 21
- Ollama for local architecture evaluation
- Optional: Node.js 22.12+ and npm to run or build the frontend outside Docker

## Quickstart

### 1. Start the infrastructure

The Core API requires a stable JWT signing key. Generate one in PowerShell
before starting Compose; keep it in your local environment or secret manager
and never commit it:

```powershell
$jwtKey = New-Object byte[] 32
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$rng.GetBytes($jwtKey)
$env:AS_SENTINEL_JWT_SECRET = [Convert]::ToBase64String($jwtKey)
```

For the first run only, provide a bootstrap administrator. This account is
created if it does not exist; its password is stored as a BCrypt hash. The
password is not changed on later restarts:

```powershell
$env:AS_SENTINEL_BOOTSTRAP_ADMIN_USERNAME = "admin"
$securePassword = Read-Host "Initial administrator password" -AsSecureString
$env:AS_SENTINEL_BOOTSTRAP_ADMIN_PASSWORD = `
  (New-Object System.Net.NetworkCredential("", $securePassword)).Password
```

From the repository root, start the services:

```powershell
docker compose up -d --build
```

The services are available at Qdrant's REST API on `http://localhost:6333`, its gRPC API on `localhost:6334`, and PostgreSQL on `localhost:5432`. The Compose file configures a local development database (`assentinel`) with the `postgres` user and `postgrespassword` password; do not use these credentials in production.

After the first administrator has been created, clear the bootstrap password
from the shell environment. Keep `AS_SENTINEL_JWT_SECRET` stable across restarts;
changing it invalidates all existing access tokens.

```powershell
Remove-Item Env:AS_SENTINEL_BOOTSTRAP_ADMIN_PASSWORD
Remove-Item Env:AS_SENTINEL_BOOTSTRAP_ADMIN_USERNAME
```

The Core schema is managed by Flyway. A new, empty database applies the initial
migration automatically. If upgrading a database previously created by
Hibernate's `ddl-auto: update`, back it up and enable the one-time baseline
before the first startup:

```powershell
$env:AS_SENTINEL_FLYWAY_BASELINE_ON_MIGRATE = "true"
docker compose up -d --build core
Remove-Item Env:AS_SENTINEL_FLYWAY_BASELINE_ON_MIGRATE
```

The baseline records the existing schema as version 1 without replaying the
initial migration over it or deleting its data. Hibernate then validates the
schema at startup, and Flyway applies later migrations such as the project
deletion cascades. Only baseline a database that already contains the current
Core schema.

### 2. Run the AI service

The architecture evaluator uses Ollama locally with the
`qwen2.5-coder:7b` model. Install Ollama for Windows from
<https://ollama.com/download/windows>, then download the model:

```powershell
ollama pull qwen2.5-coder:7b
```

Ollama normally starts its local server automatically. Verify the
installation and model before starting the AI service:

```powershell
ollama list
Invoke-RestMethod http://localhost:11434/api/tags
```

The evaluator calls Ollama's HTTP API at `http://localhost:11434`; no
additional Python Ollama client is required because the AI service uses
`httpx` directly. Keep Ollama running while evaluating files. Override the
defaults with `OLLAMA_BASE_URL` and `OLLAMA_MODEL` when needed.

From `as-sentinel-ai`, create and activate a virtual environment, then install dependencies:

```bash
python -m venv .venv
```

On Windows PowerShell:

```powershell
.\.venv\Scripts\Activate.ps1
```

On macOS/Linux:

```bash
source .venv/bin/activate
```

Then, from `as-sentinel-ai`, install dependencies and start the API:

```bash
python -m pip install -r requirements-gpu.txt
uvicorn app.main:app --reload
```

The service listens on `http://localhost:8000`. It connects to Qdrant at `localhost:6333` by default. Override the connection with the `QDRANT_HOST` and `QDRANT_PORT` environment variables.

For a CPU-only environment, install `requirements-cpu.txt` instead.

To index all ADRs from `docs/adr/` into Qdrant, run this from the repository root
after starting Qdrant:

```powershell
.\as-sentinel-ai\.venv\Scripts\python.exe .\as-sentinel-ai\scripts\ingest_adrs.py
```

The script creates the `architecture_rules` collection when needed and can
ingest a different directory with `--adr-dir`.

The AI service uses `qdrant-client` from the `1.16.x` range because the local
Docker Compose environment runs Qdrant server `v1.15.5`. Keep these versions
aligned when changing the Qdrant image or Python dependency.

### 3. Run the core service

With PostgreSQL running, start the Spring Boot application from `as-sentinel-core`:

```bash
./mvnw spring-boot:run
```

On Windows, use:

```powershell
.\mvnw.cmd spring-boot:run
```

The core service listens on `http://localhost:8080`.

### 4. Open the frontend

The frontend is included in Docker Compose. With the signing key configured
above, the initial `docker compose up -d --build` starts it at
`http://localhost:5173`. To start or rebuild only the frontend later, run:

```powershell
docker compose up -d --build web
```

This is the Vite development server, with source files mounted for hot reload.
It proxies `/api` requests to the Core service inside Compose. If the rest of
the stack is already running and only the frontend changed, use
`docker compose up -d --no-deps --build web` to rebuild just the web container.
Node.js is only needed if you choose to run or build the frontend directly on
the host.

## API endpoints

### AI service

| Method | Path | Description |
| --- | --- | --- |
| `GET` | `/` | Checks that the AI service is running. |
| `GET` | `/api/v1/rules/health/qdrant` | Checks the Qdrant connection and lists existing collections. |
| `POST` | `/api/v1/rules/init-collection` | Creates the default architecture-rules collection if it does not exist. |
| `POST` | `/api/v1/ast/structure` | Recursively scans Python files and reports classes, methods, imports, external dependencies, and statically observed call targets with class/method ownership. |
| `POST` | `/api/v1/audit/` | Audits Python files against locally retrieved rules, applies deterministic project-level checks, and reports analysis errors. |

The AST endpoint accepts a JSON body containing `directory_path`. It returns
one result per Python file, including a per-file error when syntax or file
access problems prevent parsing. The scanner ignores common generated or
environment directories such as `.venv`, `__pycache__`, `.git`, `build`, and
`dist`; it does not execute repository code.
The audit endpoint reports successfully scanned and failed files separately,
includes file-analysis errors in saved findings, and marks incomplete audits as
non-compliant rather than treating them as clean.
Scan exclusions use repository-relative paths or path-component patterns;
excluding a nested directory does not exclude its parent or sibling files.

Interactive API documentation is available at `http://localhost:8000/docs`.

### Core service

The Core API uses local accounts and stateless JWT bearer tokens. Accounts are
created by an administrator; public registration is disabled. Login is at
`POST /api/v1/auth/login` and returns a token valid for 15 minutes. Send it as
`Authorization: Bearer <token>` on protected requests. The initial admin is
seeded only when both `AS_SENTINEL_BOOTSTRAP_ADMIN_USERNAME` and
`AS_SENTINEL_BOOTSTRAP_ADMIN_PASSWORD` are set. Administrators create further
accounts with `POST /api/v1/admin/users`.
The web app keeps the access token in memory only, so a page reload requires
signing in again.

Project roles are `OWNER`, `EDITOR`, and `VIEWER`. Owners can delete projects
and manage members; editors can update settings and run audits; viewers can
read project data and audit history. Administrators can access all projects.
Existing projects upgraded by Flyway have no memberships and remain accessible
to administrators until they grant users access through the project members
API. Repository credentials are not yet supported; do not put credentials in
repository URLs.

| Method | Path | Description |
| --- | --- | --- |
| `GET` | `/api/v1/health` | Returns the core service health status. |
| `POST` | `/api/v1/auth/login` | Authenticates a local account and returns a short-lived JWT. |
| `POST` | `/api/v1/admin/users` | Creates a local user (administrator only). |
| `POST` | `/api/v1/audits` | Audits a directory through the AI engine (administrator only). |
| `POST` | `/api/v1/projects` | Creates project metadata in PostgreSQL. |
| `GET` | `/api/v1/projects` | Lists projects stored in PostgreSQL. |
| `GET` | `/api/v1/projects/{id}` | Retrieves a project by ID. |
| `DELETE` | `/api/v1/projects/{id}` | Deletes a project and cascades to its relational data (204; 404 if missing). |
| `POST` | `/api/v1/projects/{id}/audits` | Runs and persists an audit for a project. |
| `GET` | `/api/v1/projects/{id}/audits` | Lists audit runs for a project. |
| `GET` | `/api/v1/projects/{id}/audits/{auditId}` | Retrieves an audit run belonging to a project. |
| `PUT` | `/api/v1/projects/{id}/repository-source` | Configures or replaces a project's repository source. |
| `GET` | `/api/v1/projects/{id}/repository-source` | Retrieves a project's repository source. |
| `POST` | `/api/v1/projects/{id}/repository-source/sync` | Clones or fast-forward updates the repository and records its workspace and status. |
| `PATCH` | `/api/v1/projects/{id}/repository-source/status` | Updates repository source status. |
| `PUT` | `/api/v1/projects/{id}/scan-config` | Configures or replaces a project's scan settings. |
| `GET` | `/api/v1/projects/{id}/scan-config` | Retrieves a project's scan settings. |
| `DELETE` | `/api/v1/projects/{id}/scan-config` | Deletes a project's scan settings. |
| `DELETE` | `/api/v1/projects/{id}/repository-source` | Deletes a project's repository source. |
| `POST` | `/api/v1/projects/{id}/audits/configured` | Synchronizes the repository, then runs and persists an audit using the saved scan config. |
| `GET` | `/api/v1/projects/{id}/members` | Lists project members and roles. |
| `POST` | `/api/v1/projects/{id}/members` | Adds a member with a project role. |
| `DELETE` | `/api/v1/projects/{id}/members/{username}` | Removes a non-owner project member. |

The core service uses its HTTP client to consume the AI rules API. The base URL
defaults to `http://localhost:8000` and can be overridden with the
`AS_SENTINEL_AI_BASE_URL` environment variable (or the
`as-sentinel.ai.base-url` Spring property). The client currently supports:

| Method | Path | Client operation |
| --- | --- | --- |
| `GET` | `/api/v1/rules/health/qdrant` | Reads Qdrant connectivity and existing collections. |
| `POST` | `/api/v1/rules/init-collection` | Ensures the architecture-rules collection exists. |

## Tests

Run the AI service tests from `as-sentinel-ai`:

```bash
python -m pytest
```

From the repository root, the same suite can be run with:

```powershell
.\as-sentinel-ai\.venv\Scripts\python.exe -m pytest -v
```

Tests marked `integration` require a running Qdrant instance. To run only
validation and unit-level tests, use `pytest -m "not integration"`.

The AST parser and API tests run without Qdrant. Integration tests require the
infrastructure from the Quickstart to be running.

The deterministic ADR-0010 quality gate runs six labeled cases in the regular
test suite. It requires at least 95% precision and recall, no more than 5%
false positives, and evidence with a file and line for every finding. The
opt-in evaluation runs the project-level checker against four fixed cases and
measures retrieval recall across the three cases where ADR-0010 is applicable;
the retrieval threshold is at least 95%. It builds an isolated in-memory
Qdrant collection and does not modify the running Qdrant database or call
Ollama. The configured embedding model must be available locally. From
PowerShell, run it with:

```powershell
$env:RUN_AI_EVALUATIONS = "1"
python -m pytest -m ai_evaluation -v
```

Run the core service tests from `as-sentinel-core`:

```bash
./mvnw test
```

On Windows, use `.\mvnw.cmd test`.
