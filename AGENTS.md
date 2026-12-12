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
frontend/             Next.js 16 — form + Server Action calling the BFF (read frontend/AGENTS.md first)
infra/                docker-compose, OTel Collector, Grafana, Prometheus, Tempo, Kibana
docs/                 PRD, design, specs, roadmap, ADRs
scripts/              developer scripts (next-items.sh: what to work on next)
```

Package layout per Quarkus service: `br.com.lazarin.<service>.{api,domain,infra}`; `api` exists only in services that expose HTTP endpoints of their own. `domain` never imports broker, DB or HTTP types. Each service's root `package-info.java` describes its role and layout.

## Commands

```bash
./scripts/next-items.sh                            # roadmap items ready to start, with the command for each
./gradlew build                                   # compile + test all services
./gradlew :bff:quarkusDev                          # dev mode (Dev Services start RabbitMQ/Mongo/LGTM)
./gradlew :message-processor:quarkusDev
./gradlew :subscriber-service:quarkusDev
./gradlew :<service>:test                          # tests for one service
./gradlew build -Dquarkus.container-image.build=true   # build + JVM images message-delivery/<service>
(cd frontend && npm install && npm run dev)        # front end dev on :3000
(cd frontend && npm test && npm run lint && npm run build)   # front end tests and checks
docker build -t message-delivery/frontend:0.1.0-SNAPSHOT frontend   # front end image (standalone server, non-root); same tag as the service images, see APP_IMAGE_TAG
docker compose -f infra/docker-compose.yml --profile infra up -d --wait   # RabbitMQ + MongoDB + observability backends, healthy
# Port taken or other credentials? cp infra/.env.example infra/.env and edit
docker compose -f infra/docker-compose.yml --profile full up --wait   # whole system; build the four images first (above), tagged APP_IMAGE_TAG (default 0.1.0-SNAPSHOT)
scripts/smoke-test.sh                              # end-to-end smoke test on the running full stack (S15, AC-1, AC-2)
```

Docker must be running for Dev Services and integration tests. Only JDK 17+ is needed to launch Gradle: the first build downloads JDK 25 through the Gradle toolchain (foojay resolver). Versions live in `gradle/libs.versions.toml`; shared build policy lives in the convention plugin `buildSrc/src/main/groovy/message-delivery.quarkus-service.gradle`. A new service applies `id 'message-delivery.quarkus-service'` and lists only its Quarkus extensions.

## Conventions

- **Language**: names in code, logs and docs follow `GLOSSARY.md` (Message, Source, Destination, Original text, Translated text, Submission, Delivery, Attempt, Subscriber, Message status, Dead-lettered message). If you need a new term, add it to the glossary in the same PR.
- **Contracts**: implement exactly what `docs/specs.md` says. If the spec is wrong or incomplete, change the spec in the same PR and say so in the PR description.
- **Decisions**: do not contradict an ADR. To change one, add a new ADR that supersedes it.
- **Configuration**: everything tunable lives in `application.properties` with a sensible default. Use `%dev`/`%test`/`%prod` profiles. No hard-coded URLs, timeouts or retry counts in code.
- **PII**: never log a raw phone number. Use the service's single masking function. Message texts appear in logs only inside the Subscriber CloudEvent.
- **Logging**: every line handled for a Message carries `messageId` in the MDC.
- **Errors in `catch` blocks**: every `catch` block logs before it rethrows, wraps, or swallows the exception. The log line must let someone troubleshoot without reading the code:
  - **What failed**: the operation in glossary terms ("publish Submission to exchange", "record Message", "deliver to Subscriber, Attempt 2 of 3"), not the exception class name.
  - **Context**: identifiers and inputs that locate the failure (`messageId` via MDC, Attempt number, exchange/queue/collection name, target URL host, elapsed time or timeout). Masked values only; never a raw phone number or Message text.
  - **Outcome**: what the code does next (retrying, rejecting to dead-letter queue, returning 502, ignoring because X). A deliberate silent catch states why ignoring is safe.
  - **Cause**: when a failure has an underlying cause, pass the exception as the last argument so the stack trace and cause chain are kept. Never log only `e.getMessage()`. A rejection of input (a domain validation that has no underlying cause) logs its reason alone, with no throwable.
  - **Level**: `ERROR` when the operation fails for good or needs a human; `WARN` for expected, recoverable failures (retry scheduled, Subscriber unavailable); never `INFO`/`DEBUG` for a caught failure.
  - **Once per failure**: log where the context is richest. A catch does not log again when the failure is already logged at a deeper catch, or when the boundary that handles it (exception mapper, failure handler, consumer, resource) logs it with its outcome. Say so in a one-line comment at the catch.

  Example: `log.errorf(e, "Could not deliver Message to Subscriber (Attempt %d of %d, timeout %s); scheduling retry", attempt, max, timeout)`
- **Tests**: every item ships with the tests listed in its spec section. See "What 'tests' means" below.
- **Next.js upgrade reminders**: `frontend/AGENTS.md` is regenerated by `next dev`/`next build` and asks agents to follow CLI upgrade reminders. Do not upgrade Next.js or change its config because of a reminder unless the current roadmap item is about that upgrade; note the reminder in the PR instead.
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
   - `SubscriberClient.attempt(Message, int)` hides HTTP, timeout and response classification for one Attempt. It returns an `AttemptResult`; retries are scheduled through `RetryQueues` (ADR-0005).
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
- [ ] **Unhelpful catch**: `catch` block that rethrows, wraps, or swallows without a log, or logs only the exception with no operation, context, or outcome

## Per-item workflow

Work is tracked in [docs/roadmap.md](docs/roadmap.md). One roadmap item = one branch = one PR. Steps:

1. **Pick** the item you were given, or the next one listed by `./scripts/next-items.sh`. Every item in its **Depends on** column must be `done`; otherwise do not start it. If it's blocked by something external, set `blocked` and write the reason in Notes.
2. **Start**: create the branch `item/<ID>-<slug>` (e.g. `item/M1.2-bff-endpoint`) from an up-to-date `origin/main` and push it right away (`git push -u origin HEAD`). The pushed branch is what marks the item as in progress.
3. **Design**: read the linked spec section(s). Write interface comments first, and do "design it twice" for non-trivial interfaces.
4. **Implement + test**: write the unit and service integration tests required by the spec section (see "What 'tests' means"), using TDD where practical.
5. **Simplify**: run the `/simplify` skill on the changes and apply its fixes. Re-check the red-flag checklist.
6. **Review**: run the `/code-review` skill on the branch. Fix every confirmed finding, or justify it in the PR.
7. **Verify the definition of done** (below) with real command output.
8. **Close the item**: set it to `done` in `docs/roadmap.md` and update any spec/glossary/ADR touched. All of this goes in the same PR.
   - **Carry follow-ups forward**: anything a later item must know or do (an open red flag, a deferred fix, a trap you found) goes in the **Notes** column of that item's row in `docs/roadmap.md`, in this PR. If no existing item covers it, add a new row. The PR description may repeat it but must never be its only home. Red flags that need no future work stay in the PR only.
9. **Open the PR** with `gh pr create`:
   - Title: `<ID>: <item title>`.
   - Body: summary, linked spec sections, a "Design it twice" note, remaining red flags with justification, and test evidence.

Never mark an item `done` on a branch whose tests fail.

## Parallel sessions

Several agent sessions can work at the same time: one session = one worktree = one roadmap item. `./scripts/next-items.sh` prints the command that starts each one.

- **Check before starting**: if `./scripts/next-items.sh` does not list your item as ready, stop and tell the user.
- **Never push to `main`**. Changes reach it only through PRs the user merges. Do not edit another worktree.
- **Docker Compose**: in this worktree, copy `infra/.env.example` to `infra/.env` and set a unique `COMPOSE_PROJECT_NAME` (e.g. `message-delivery-m1-1`) and free host ports.
- **Images**: add `-Dquarkus.container-image.tag=<worktree>` when building service images, and use the same tag for the front end image.
- **Dev mode**: set `QUARKUS_HTTP_PORT` to a free port (`PORT` for the front end).
- **Clean up only what you started**: no `pkill -f quarkusDev`, no bulk removal of containers or images.
- **After another item merges**: `./scripts/sync.sh` fetches, rebases the current branch on `origin/main` (refuses with uncommitted changes, never pushes) and lists the items ready to start.
- **Before the PR**: rebase on `origin/main` (`./scripts/sync.sh`) and rerun the tests. On a roadmap conflict, keep the other items' rows as they are on `main`.

## Definition of done

- [ ] Behavior matches the linked spec section(s); spec updated if it changed.
- [ ] Tests from the spec exist and pass: `./gradlew build`; for `frontend/`, `npm test && npm run lint && npm run build` (Playwright from M4.4).
- [ ] From M0.5 onward: `docker compose --profile full up` starts the system and all health checks pass.
- [ ] From M4.1 onward (once M4.1 is `done`): the end-to-end smoke test passes against the compose stack.
- [ ] No raw phone number in logs; `messageId` present in log lines for Message handling.
- [ ] Every `catch` block logs what failed, context, and outcome before rethrow or swallow.
- [ ] `/simplify` and `/code-review` run; findings fixed or justified.
- [ ] Red-flag checklist reviewed; no unjustified flags.
- [ ] `docs/roadmap.md` status updated; glossary/ADR updated if needed.
- [ ] PR opened.
