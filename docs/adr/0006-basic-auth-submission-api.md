# Protect the Submission API with HTTP Basic credentials of the front end

**Status**: accepted (L.5). PRD v1 left authentication out; this adds it for the one public write path, the BFF's `POST /api/messages`.

The BFF answers `POST /api/messages` only to a caller that presents HTTP Basic credentials of the `submitter` login. The login's password is `BFF_SUBMITTER_PASSWORD`, read by the BFF and by the front end, which is the only caller: its Server Action sends the credentials, the browser never does. The check uses Quarkus's own Basic authentication with the embedded realm (`quarkus-elytron-security-properties-file`), so no identity server runs. Health endpoints and the Processor's status query (S16) stay unprotected; the status query is reachable only on the compose network.

This authenticates the front end as a client of the BFF, not each Submitter. Submitters have no login, so the system does not know who submitted a Message. Recording a Submitter's identity needs a login in the front end and a new decision.

## Considered Options

- **OpenID Connect with Keycloak.** Rejected for v1: it needs an identity server in compose and in dev mode, and a login flow in the front end. Each of those is larger than the risk it removes on a local study system. Revisit when Submitters need their own accounts.
- **A static API key header checked by a hand-written filter.** Rejected: the Quarkus Basic mechanism gives the same protection with the framework's permission check, its `401` and `WWW-Authenticate` handling, and no custom code to test.
- **Basic credentials checked against a database (Jakarta Persistence identity provider).** Rejected: the database would hold one login. Configuration is simpler.

## Consequences

- The embedded realm is the option the Quarkus guide marks for testing only. It holds one plain-text password from the environment, so the BFF fails to start when `BFF_SUBMITTER_PASSWORD` is unset outside dev and test. Anything exposed beyond a laptop needs TLS in front of the BFF (Basic credentials are base64, not encrypted) and a real identity store.
- Compose gives both services the local default `submitter`, as RabbitMQ does. Change it in `infra/.env`; the BFF and the front end must agree.
- Unauthenticated Submissions get `401` from the framework, before validation or publishing. Nothing reaches the broker, and the body is not logged.
- Scripts that submit directly to the BFF (`smoke-test.sh`, `failure-scenarios.sh`) send the same credentials.
