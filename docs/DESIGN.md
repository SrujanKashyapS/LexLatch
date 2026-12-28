# Technical design and trade-offs

## What makes this different from basic CRUD?

The important part is not storing employee requests; it is separating policy retrieval, AI proposal, verification, persistence and human review. An LLM can be wrong even if its response looks convincing. LexLatch does not accept its output unless the proposed outcome and policy ID match trusted, deterministic checks. The audit trail makes the reason visible.

## Why Spring Boot?

It provides a dependency injection container, embedded HTTP server, JSON serialization, validation, database and monitoring integration. The controller is the HTTP boundary; the service orchestrates the workflow; the repository abstracts persistence. The project uses constructor injection, so the workflow can receive a fake planner in unit tests.

## End-to-end request flow

1. The browser calls POST /api/cases with text and optional numeric facts.
2. Spring deserializes JSON into Submission and Bean Validation checks size / numeric bounds.
3. Workflow runs a keyword guardrail and retrieves matching clauses.
4. If zero or multiple clauses match, the result needs manual review. If a single clause matches but facts are missing, the result needs information.
5. DecisionRules computes an expected result from the numeric inputs and policy thresholds.
6. The planner emits a policy ID and outcome. Local mode is deterministic; live mode makes one Groq call.
7. Workflow checks the proposal against trusted evidence and the rule. A mismatch or API error fails closed to manual review.
8. CaseStore creates the JPA record and audit events in one transaction. The controller responds 201 with a Location header.
9. A reviewer confirms or overrides the assessment via POST /api/cases/{id}/review. The original assessment remains intact.

## Design questions

**Is this RAG?** It is a small retrieval-augmented proposal workflow. Retrieval is lexical alias matching over three synthetic policy clauses. The live planner sees retrieved evidence and structured facts. It does not use embeddings or a vector database.

**Is this agentic AI?** It is a bounded, tool-oriented AI workflow: policy retrieval, a deterministic rule tool, optional LLM proposal and verification. It is not a framework-based autonomous multi-agent system. The LLM cannot directly execute any actions.

**Why use deterministic rules if an LLM produces the same answer?** The LLM demonstrates a proposal boundary and can flag uncertainty. Rules are deliberately authoritative for straightforward, quantifiable policies. For these particular mock policies the LLM is optional, and keeping the rule engine authoritative is the safety property. In a larger corpus an AI layer could help identify clauses or extract facts, but those predictions would also need validation.

**How do you prevent hallucination?** The verifier accepts only the retrieved policy ID and expected enum outcome. Model-generated rationale is not accepted. A hallucinated ID, mismatch or malformed response causes manual review. This is not proof against every kind of hallucination or prompt injection.

**Why not put the LLM call inside a transaction?** Network I/O can be slow or fail. Keeping a database transaction open during the call holds resources unnecessarily. Compute assessment first, then persist its complete result atomically.

**Why optimistic locking?** Two reviewers may read the same pending case and attempt conflicting updates. The entity's version column allows the ORM to detect a concurrent update and reject one transaction. A repeat review also fails because a case is no longer pending.

**What does @Transactional do?** It defines the transaction boundary used by Spring; changes to the entity and ordered audit events commit together, and failed transactions can roll back.

**How is the service observable?** Parameterized SLF4J logs include case UUID, outcome and mode, but not request text or API key. Spring Boot Actuator exposes health and Micrometer metrics in this local prototype. Domain audit events add explainability independent of infrastructure logs.

**How do the tests work?** Workflow unit tests supply fake planners to test normal, wrong-citation, wrong-outcome and provider-failure paths. Spring MVC integration tests exercise validation, case creation, database retrieval and review. A GitHub Actions workflow runs mvn verify.

**How would you scale this?** Start with stateless backend instances and a shared relational database. Introduce authentication/authorization, schema migrations, queue-based processing for slow inference, idempotency keys for submissions, and an outbox for guaranteed event publication. Put access controls and data minimization in place before sending HR data to an external model. The current application is not distributed.
