# CloudEvents are created only inside the Subscriber Service

The BFF→RabbitMQ hop and the Processor→Subscriber HTTP hop carry the plain Message JSON. The Subscriber Service is the only place where a CloudEvent (spec 1.0, structured JSON form) is built: it wraps each received Message as `data` and writes the envelope as a log line. This matches the requirement, which places CloudEvents at the Subscriber, and it keeps the envelope format out of the BFF and the Processor.

## Considered Options

- **CloudEvents on every hop (AMQP binding + HTTP binding).** One envelope standard end to end, but every service would depend on the CloudEvents SDK, and envelope attributes would duplicate fields already in the Message. Rejected to keep the BFF and the Processor simple.

## Consequences

- The Subscriber sets `id` to the Message ID and `source` to `/message-processor`. Duplicated Deliveries show up in Kibana as repeated `id`s.
- Moving to CloudEvents on the wire later is a contract change on both hops and needs a new ADR.
