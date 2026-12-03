# AGENTS.md

Instructions for AI coding agents (and humans) working in this repository. `CLAUDE.md` is a symlink to this file.

## What this is

A study system:
1. A Next.js front end submits a **Message** to a Quarkus **BFF**.
2. The BFF publishes it to **RabbitMQ**.
3. The **Message Processor** records it in **MongoDB** and delivers it to the **Subscriber Service**.
4. The Subscriber logs it as a **CloudEvent**.

Logs go to Kibana; metrics and traces go to Grafana.

Read before changing anything:

| Doc | Use it for |
|---|---|
| [docs/PRD.md](docs/PRD.md) | What and why; acceptance criteria AC-1…AC-9 |
| [docs/design.md](docs/design.md) | Architecture, flows, topology, data model |
| [docs/specs.md](docs/specs.md) | Exact contracts (S1…S15); the source of truth for behavior |
| [docs/roadmap.md](docs/roadmap.md) | Items, status, dependencies; what to work on next |
| [docs/adr/](docs/adr/) | Decisions you must not silently undo |
| [GLOSSARY.md](GLOSSARY.md) | Domain language; use these words in code, logs, docs |

## Repository map

```
bff/                  Quarkus — Submission API, validation, publish with confirms
message-processor/    Quarkus — consume, record (MongoDB), deliver, retry, ack/reject
subscriber-service/   Quarkus — receive Delivery, log CloudEvent, failure injection
frontend/             Next.js — form + Server Action calling the BFF
infra/                docker-compose, OTel Collector, Grafana, Prometheus, Tempo, Kibana
docs/                 PRD, design, specs, roadmap, ADRs
```

Package layout per Quarkus service: `br.com.lazarin.<service>.{api,domain,infra}`; `api` exists only in services that expose HTTP endpoints of their own. `domain` never imports broker, DB or HTTP types. Each service's root `package-info.java` describes its role and layout.

## Commands

```bash
./gradlew build                                   # compile + test all services
./gradlew :bff:quarkusDev                          # dev mode (Dev Services start RabbitMQ/Mongo/LGTM)
./gradlew :message-processor:quarkusDev
./gradlew :subscriber-service:quarkusDev
./gradlew :<service>:test                          # tests for one service
./gradlew build -Dquarkus.container-image.build=true   # build + JVM images message-delivery/<service>
(cd frontend && npm install && npm run dev)        # front end dev
docker compose -f infra/docker-compose.yml --profile infra up -d --wait   # RabbitMQ + MongoDB, healthy
# Port taken or other credentials? cp infra/.env.example infra/.env and edit
docker compose -f infra/docker-compose.yml --profile full up --build  # whole system
```

Docker must be running for Dev Services and integration tests. Only JDK 17+ is needed to launch Gradle: the first build downloads JDK 25 through the Gradle toolchain (foojay resolver). Versions live in `gradle/libs.versions.toml`; shared build policy lives in the convention plugin `buildSrc/src/main/groovy/message-delivery.quarkus-service.gradle`. A new service applies `id 'message-delivery.quarkus-service'` and lists only its Quarkus extensions.

## Conventions

- **Language**: names in code, logs and docs follow `GLOSSARY.md` (Message, Source, Destination, Original text, Translated text, Submission, Delivery, Attempt, Subscriber, Message status, Dead-lettered message). If you need a new term, add it to the glossary in the same PR.
- **Contracts**: implement exactly what `docs/specs.md` says. If the spec is wrong or incomplete, change the spec in the same PR and say so in the PR description.
- **Decisions**: do not contradict an ADR. To change one, add a new ADR that supersedes it.
- **Configuration**: everything tunable lives in `application.properties` with a sensible default. Use `%dev`/`%test`/`%prod` profiles. No hard-coded URLs, timeouts or retry counts in code.
- **PII**: never log a raw phone number. Use the service's single masking function. Message texts appear in logs only inside the Subscriber CloudEvent.
- **Logging**: every line handled for a Message carries `messageId` in the MDC.
- **Tests**: every item ships with the tests listed in its spec section. See "What 'tests' means" below.
- **Java 25, Quarkus, Gradle Groovy DSL** (build scripts are `*.gradle`, not `*.gradle.kts`). Prefer Quarkus extensions over hand-rolled integration.

### What "tests" means

There are three layers. Each roadmap item writes the unit and service integration tests that its spec section lists. Whole-system tests are their own roadmap items.

| Layer | Scope | Containers | How to run |
|---|---|---|---|
| **Unit** | Pure logic: phone normalization, text rules, masking, CloudEvent building, Delivery outcome classification | None | `./gradlew :<service>:test` (milliseconds) |
| **Service integration** | One service at a time through its real interfaces (REST, AMQP, MongoDB) | Real RabbitMQ and MongoDB, started automatically by Quarkus Dev Services (Testcontainers). Neighbouring services are faked: WireMock replaces the Subscriber in Processor tests; BFF tests read published messages from RabbitMQ directly. **Docker must be running.** | `@QuarkusTest`, run by `./gradlew build` |
| **Whole-system end-to-end** | Front end → BFF → RabbitMQ → Processor → MongoDB → Subscriber, all as compose containers | Full compose stack | Smoke test (M4.1), failure scenarios (M4.2), Playwright (M4.4) |

Never mock RabbitMQ or MongoDB; use Dev Services.

## Design philosophy — *A Philosophy of Software Design*

Code here follows John Ousterhout's *A Philosophy of Software Design*. The goal is to **minimize complexity**, meaning anything that makes the system hard to understand or change. Complexity shows up as three symptoms:
- **change amplification**: one change needs edits in many places
- **cognitive load**: how much a developer must know to make a change
- **unknown unknowns**: what you need to know isn't obvious

### Principles and how they apply here

1. **Work strategically, not tactically.** Working code is not enough. Spend roughly 10–20% of each item improving the design around it. Don't leave a "quick fix" for the next item to untangle.
2. **Deep modules.** A module's interface should be much simpler than its implementation.
   - `PhoneNumber.parse(String raw)` hides all Brazilian normalization, DDD validation and formatting. It returns a value or a validation failure, and callers never see regexes or DDD lists.
   - `SubscriberClient.deliver(Message)` hides HTTP, timeout, retry and response classification. It returns a Delivery outcome.
   - `CloudEventLogger.log(Message)` hides the CloudEvents SDK and masking.
3. **Information hiding; avoid information leakage.** Each design decision is known by exactly one module:
   - RabbitMQ names and topology belong to the messaging adapter.
   - The MongoDB document shape belongs to the persistence adapter.
   - The CloudEvent envelope belongs to `CloudEventLogger`.
   - If two modules must change together for one decision, merge them or move the knowledge.
4. **Avoid temporal decomposition.** Structure code around knowledge, not around the order of steps. ("ReadStep → ValidateStep → WriteStep" classes that all know the Message format are leakage.)
5. **Different layer, different abstraction.** Each layer adds its own abstraction:
   - A resource → service → repository chain where each method just forwards its arguments is a red flag.
   - Remove pass-through methods and pass-through variables. Use context objects or CDI injection instead of threading parameters through layers that don't use them.
6. **Pull complexity downward.** The module with the knowledge handles the complexity. Callers don't choose timeouts, retry counts or exchange names; configuration has sensible defaults.
7. **Define errors out of existence.** Shape semantics so error cases disappear:
   - Blank `translatedText` means absent; it is not an error.
   - An upsert by Message ID makes redelivery a normal case, not a duplicate-key error.
   - Mask functions accept any string.
   - Where exceptions remain, handle them in **one place per service** (a single exception mapper / failure handler).
8. **Somewhat general-purpose modules.** Interfaces should be a bit more general than today's single use, with special cases pushed to the edges. Don't scatter `if (failMode == …)` through the Subscriber; failure injection is one filter.
9. **Design it twice.** For every non-trivial interface, sketch at least two alternatives and pick one. Put a short "Design it twice" note in the PR description.
10. **Comments describe what the code can't.**
    - Write interface comments (class and public method Javadoc) **first**, before the implementation. They state abstraction, invariants, units and why.
    - Implementation comments explain non-obvious *why*.
    - Never write comments that repeat the code.
    - If a comment is hard to write, the design is probably wrong.
11. **Names are precise and consistent.** Use glossary terms, the same name for the same thing everywhere, and no vague names (`data`, `info`, `manager`, `handler`, `util`, `process`) unless qualified. If a name is hard to pick, rethink the abstraction.
12. **Consistency and obviousness.** Follow existing patterns in the codebase. Code should be readable without hunting for context.

### Red-flag checklist

Run this checklist during `/simplify` and `/code-review`, and list any remaining flags with justification in the PR:

- [ ] **Shallow module**: interface nearly as complex as implementation
- [ ] **Information leakage**: same knowledge in more than one module
- [ ] **Temporal decomposition**: structure mirrors execution order, not knowledge
- [ ] **Overexposure**: callers must know about rarely used features to use common ones
- [ ] **Pass-through method / variable**
- [ ] **Repetition**: same non-trivial code in several places
- [ ] **Special-general mixture**: special-case code inside a general mechanism
- [ ] **Conjoined methods**: can't understand one without reading the other
- [ ] **Comment repeats code**
- [ ] **Implementation documentation contaminates interface**
- [ ] **Vague name**
- [ ] **Hard to pick name**
- [ ] **Hard to describe**: the interface comment is long or full of caveats
- [ ] **Non-obvious code**

## Per-item workflow

Work is tracked in [docs/roadmap.md](docs/roadmap.md). One roadmap item = one branch = one PR. Steps:

1. **Pick** the next item. Every item in its **Depends on** column must be `done`; otherwise do not start it. If it's blocked by something external, set `blocked` and write the reason in Notes.
2. **Start**: create the branch `item/<ID>-<slug>` (e.g. `item/M1.2-bff-endpoint`) from `main`. Set the item to `in-progress` and update the Summary counts.
3. **Design**: read the linked spec section(s). Write interface comments first, and do "design it twice" for non-trivial interfaces.
4. **Implement + test**: write the unit and service integration tests required by the spec section (see "What 'tests' means"), using TDD where practical.
5. **Simplify**: run the `/simplify` skill on the changes and apply its fixes. Re-check the red-flag checklist.
6. **Review**: run the `/code-review` skill on the branch. Fix every confirmed finding, or justify it in the PR.
7. **Verify the definition of done** (below) with real command output.
8. **Close the item**: set it to `done` in `docs/roadmap.md`, update the Summary counts, and update any spec/glossary/ADR touched. All of this goes in the same PR.
9. **Open the PR** with `gh pr create`:
   - Title: `<ID>: <item title>`.
   - Body: summary, linked spec sections, a "Design it twice" note, remaining red flags with justification, and test evidence.

Never mark an item `done` on a branch whose tests fail.

## Definition of done

- [ ] Behavior matches the linked spec section(s); spec updated if it changed.
- [ ] Tests from the spec exist and pass: `./gradlew build` (and `npm test` for `frontend/`).
- [ ] From M0.5 onward: `docker compose --profile full up` starts the system and all health checks pass.
- [ ] From M4.1 onward (once M4.1 is `done`): the end-to-end smoke test passes against the compose stack.
- [ ] No raw phone number in logs; `messageId` present in log lines for Message handling.
- [ ] `/simplify` and `/code-review` run; findings fixed or justified.
- [ ] Red-flag checklist reviewed; no unjustified flags.
- [ ] `docs/roadmap.md` status and Summary updated; glossary/ADR updated if needed.
- [ ] PR opened.
