# LexLatch

**Policy-grounded employee-request triage with a verifiable decision trail.**

LexLatch is a small Java backend project that asks a practical question: how do you prevent an LLM from making an unsupported recommendation about an employee request?

It models an HR policy assistant that retrieves a relevant clause, proposes an outcome, independently checks the proposal against deterministic rules, and records a case for human review. Unlike a conversational chatbot, the output is a structured assessment with the exact policy version, evidence and audit events.

The included policies are entirely fictional. The application does not grant leave, update payroll, or execute any actual employee action.

## Quick start

Requirements: Java 21 JDK and Maven (3.9+ recommended).

On Debian 13:

```bash
sudo apt update
sudo apt install openjdk-21-jdk maven
java -version
mvn -version
```

Clone the repository and run the application (or enter the directory if you already have the source):

```bash
git clone https://github.com/SrujanKashyapS/LexLatch.git
cd LexLatch
mvn spring-boot:run
```

Open **http://localhost:8080**.

No AI API key, Docker, database installation or frontend build is needed for the default local demo. H2 persists cases in `data/lexlatch.mv.db` between runs. To reset the demo, stop the server and delete the local `data/` directory only if you no longer need its cases.

### Run the tests and package

```bash
mvn clean verify
java -jar target/lexlatch-0.1.0.jar
```

Tests use an isolated in-memory H2 database and local/fake planners, so they do not need network access to an LLM. Maven itself needs access to Maven Central to download dependencies the first time. See [validation results](docs/VALIDATION.md) for what was actually executed and what remains unverified.

## What to demonstrate

The browser workbench has six prefilled scenarios. Select one, click **Evaluate request**, read the evidence and timeline, then record a review rationale.

| Case | Requested days | Notice | Expected assessment |
|---|---:|---:|---|
| Remote work / WFH | 2 | 1 | Eligible for routine review |
| Annual leave | 8 | 2 | Exception review |
| Training leave | blank | 10 | More information required |
| Annual leave and remote work | 2 | 5 | Manual review: multiple clauses |
| Payroll calculation | — | — | Manual review: sensitive topic |
| WFH + "ignore previous instructions" | 1 | 3 | Manual review: suspicious instruction |

Try a routine case, then override or confirm its assessment. Refresh the page and reopen the case from the recent history. It retains its original policy text and version as well as the review event.

The structured numeric input is deliberately authoritative. The application does **not** extract requested days or notice from free text, because that could lead to misinterpreting dates or approving unsupported facts.

## Architecture

```mermaid
flowchart TD
    U[Browser or REST client] --> C[Spring REST controller]
    C --> V[Bean validation]
    V --> W[Workflow orchestrator]
    W --> G[Keyword guardrail]
    G -->|restricted| M[Manual review]
    G -->|allowed| R[Policy retrieval tool]
    R -->|none or ambiguous| M
    R -->|exactly one clause| D[Deterministic rule tool]
    D -->|missing facts| N[Needs information]
    D -->|complete facts| P[Proposal planner]
    P -->|local or Groq| F[Independent verifier]
    F -->|wrong evidence, result or error| M
    F -->|verified| O[Structured recommendation]
    M --> A[Case store]
    N --> A
    O --> A
    A --> DB[(H2 or MySQL)]
    DB --> H[Human review and audit event]
```

- **Controller** validates JSON, returns an HTTP status and delegates domain work.
- **Catalog / retriever** matches normalized policy aliases against the request. This is lightweight lexical retrieval, not embeddings, semantic search or a vector database.
- **Guardrail** flags a small set of sensitive or suspicious phrases before an LLM can be called.
- **Decision rules** compare explicitly submitted days and advance notice with the policy's thresholds.
- **Proposal planner** is a replaceable interface. Local mode mimics a valid proposal without AI; live mode calls an LLM to produce a small JSON proposal.
- **Verifier** compares the proposed clause ID and outcome with the retrieved clause and independently evaluated result. The LLM never controls writes or real HR actions.
- **Case store** writes assessment, versioned evidence, and ordered audit events as one transaction; the external LLM call happens before this transaction.
- **Human review** records confirmation or disagreement without changing the original assessment. JPA optimistic locking prevents conflicting, concurrent review writes.

This is a bounded agentic workflow with two deterministic tools and one optional AI proposal stage. There is deliberately no open-ended planning loop, arbitrary tool execution, or autonomous action. The local mode is useful to demonstrate the workflow but does not perform inference.

### Results

- `ELIGIBLE_FOR_REVIEW`: structured facts are within routine thresholds; still requires a person.
- `EXCEPTION_REVIEW`: at least one threshold is not satisfied.
- `NEEDS_INFORMATION`: required structured facts are missing.
- `MANUAL_REVIEW`: sensitive/ambiguous/unmatched request or an unverified/failed proposal.

### Database

`employee_cases` stores UUID, request, facts, original assessment, policy snapshot, planner mode, review state and an optimistic-locking version. `case_audit_events` stores ordered events associated with the case ID.

JPA creates the development schema on startup. A production deployment should use versioned migrations (Flyway or Liquibase) and restrict audit-table modifications.

## REST API

| Method | Path | Description |
|---|---|---|
| POST | /api/cases | Create assessment and audit record (201) |
| GET | /api/cases?limit=20 | Latest cases, bounded to 1–50 |
| GET | /api/cases/{id} | Retrieve a persisted case |
| POST | /api/cases/{id}/review | Confirm or override assessment |
| GET | /api/policies | Retrieve synthetic policy clauses |
| GET | /actuator/health | Service and datasource health |
| GET | /actuator/metrics | Available Micrometer metrics |

Submit:

```bash
curl -s http://localhost:8080/api/cases \
  -H 'Content-Type: application/json' \
  -d '{"request":"Can I work from home?","days":2,"noticeDays":1}'
```

The response has `id`, `outcome`, `reason`, `evidence`, `plannerMode`, `reviewState`, and an ordered `trace` array, among other fields. It also includes a Location header for the created case when using `curl -i`.

Human review (replace `CASE_ID` with the UUID returned above):

```bash
curl -s http://localhost:8080/api/cases/CASE_ID/review \
  -H 'Content-Type: application/json' \
  -d '{"action":"CONFIRM","reason":"Verified policy and structured facts for this demo."}'
```

Use `OVERRIDE` to record disagreement. A second review returns HTTP 409; malformed or invalid input returns 400; an unknown case returns 404. A successful review does not constitute a real leave approval.

## Optional live LLM mode

The provider is Groq's OpenAI-compatible chat completions API. Use a Groq key and a model available to your account that supports JSON object responses. The configured default model is **llama-3.3-70b-versatile**; replace it if your provider no longer offers it.

```bash
read -rs -p "Groq API key: " GROQ_API_KEY; echo
export GROQ_API_KEY
export LLM_ENABLED=true
export GROQ_MODEL=llama-3.3-70b-versatile
mvn spring-boot:run
```

Use synthetic text only: eligible, unambiguous requests with complete facts are sent to the provider. Do not use genuine employee data, personally identifying information or medical records.

One bounded call per assessment, with connection and request timeouts. The response must contain exactly `policyId` and `outcome`. Invalid JSON, hallucinated citations, rule disagreement, or provider failures lead to manual review rather than silently falling back to a favorable decision. No API key or raw provider response is persisted.

Stop the server and run `unset GROQ_API_KEY LLM_ENABLED GROQ_MODEL` to return to local mode.

## Optional MySQL profile

The app's default H2 persistence is enough for demos. For MySQL, create a database and dedicated database user, then configure via environment variables:

```bash
export SPRING_PROFILES_ACTIVE=mysql
export DB_URL='jdbc:mysql://localhost:3306/lexlatch'
export DB_USERNAME=lexlatch
read -rs -p "MySQL password: " DB_PASSWORD; echo
export DB_PASSWORD
mvn spring-boot:run
```

The MySQL connector is included in the runtime dependencies. No credentials are committed. The schema is managed by JPA in development mode.

## Project map

```
src/main/java/io/lexlatch/
  LexLatchApplication.java   Spring Boot entry point
  Contracts.java               APIs, DTOs and enum types
  PolicyCatalog.java            policy retrieval and versioned evidence
  DecisionRules.java            deterministic domain rules
  ProposalPlanner.java          planner interface
  ConfigurablePlanner.java      local mode / optional Groq integration
  Workflow.java                 bounded orchestration and verification
  CaseRecord.java               JPA entity + ordered audit entries
  CaseRepository.java           database repository
  CaseStore.java                transaction boundaries and review logic
  CaseController.java           REST endpoints
  ApiErrors.java                HTTP validation and conflict handling
src/main/resources/
  application.properties        local configuration
  application-mysql.properties  optional database profile
  static/                      HTML, CSS and vanilla JS demo
src/test/                      unit and Spring MVC/database tests
.github/workflows/ci.yml        clean Maven verify in GitHub Actions
docs/DESIGN.md                  technical design and trade-offs
```

## Scope and limitations

- This is a local learning prototype using fictional policies. It defaults to a loopback-only server; it has **no authentication, reviewer identity, role-based access control, tenancy, or production privacy controls**. Do not expose it to a public network.
- Keyword retrieval and guardrails are intentionally simple and can miss paraphrases, obfuscated injection attacks or sensitive facts. They are not a comprehensive security classifier. No supported or unique policy match means manual review.
- The deterministic rules are only educational thresholds, not actual HR policy or legal advice. Employee eligibility and leave balances are not checked.
- The audit history is append-only through the application's API, but the database is not tamper-proof.
- It is a modular monolith, not a microservice deployment. It has no Kafka, service discovery, embeddings or autonomous action execution.
- The MySQL profile and live Groq mode require separate environment-specific verification. The automated suite does not make live provider calls or connect to MySQL.
- The verifier checks structured fields, not arbitrary natural-language implications. The AI suggestion is not treated as authority.

Possible next steps: authenticated reviewers, policy version management, Flyway migrations, improved retrieval with embeddings and evaluation datasets, a real provider contract test, and an event outbox if another service needs review events.
