# Authentication is out of scope for v1

**Status**: accepted. Keeps the PRD non-goal "Authentication and authorization" ([PRD §3](../PRD.md)) as it is. Revisit when Submitters need their own accounts or the BFF is exposed beyond a local machine.

The Submission API (`POST /api/messages`, [S4](../specs.md#s4-bff-api)) accepts requests without credentials, and the front end does not identify Submitters. The services run on a local compose network. RabbitMQ has local default credentials and MongoDB has no authentication ([S14](../specs.md#s14-build-and-runtime)).

## Considered Options

The roadmap item L.5 (Authentication) was prototyped, then dropped (PR #42, closed unmerged; branch deleted). Options weighed:

- **HTTP Basic on the BFF with the Quarkus embedded realm**, the front end as the only client. Smallest option that worked, but the embedded realm is test-only per the Quarkus guide, and the password would be plain text in the environment. Not worth the extra configuration, failure modes and script changes for a local study system.
- **OpenID Connect with Keycloak.** Needs an identity server in compose and in dev mode, plus a login flow in the front end. Too large for v1.
- **A hand-written API-key filter.** Custom security code the framework would otherwise cover. Rejected.
- **Credentials in a database.** Adds a store for one login. Rejected.

## Consequences

- Anyone who can reach the BFF port can submit Messages. Compose publishes the BFF only on `127.0.0.1`, so that is the local machine.
- Nothing in the code, config or scripts carries credentials for the BFF. The roadmap has no L.5 row.
- Before any non-local deployment, decide on authentication with a new ADR that supersedes this one, and add it to the roadmap.
