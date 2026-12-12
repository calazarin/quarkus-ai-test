# Acknowledge the broker only after Delivery; retry in-process, then dead-letter

**Status**: the retry part is superseded by [ADR-0005](0005-delayed-queue-retry.md): retries now wait in delayed retry queues, not in the Processor. The acknowledgement and dead-letter decisions stand.

The Message Processor acknowledges a RabbitMQ message only after the Subscriber answers 2xx. That way a crash or failed Delivery never loses a Message. Delivery failures are retried in-process: MicroProfile Fault Tolerance `@Retry`, 3 retries with exponential backoff and jitter, 2 s timeout per Attempt. A 4xx answer is never retried. When Delivery is abandoned, the message is rejected without requeue, so RabbitMQ routes it through the dead-letter exchange `messages.dlx` to `messages.dlq`. The Message is marked Failed and kept for manual inspection.

## Considered Options

- **Nack with requeue forever.** Rejected: one poison message loops indefinitely and starves the queue.
- **Delayed retry queues (TTL + DLX chains).** Rejected for v1: it survives restarts during backoff, but it doubles the broker topology and spreads retry logic across broker config and code. Revisit if backoff windows grow beyond seconds.

## Consequences

- Delivery is at-least-once. Redelivery happens if the process dies between the Subscriber's 2xx and the ack. The Processor stores Messages by upsert on Message ID, so redelivery is harmless, and the Subscriber accepts duplicates.
- While a Message is in backoff it holds one prefetch slot (prefetch 10), so a slow Subscriber lowers throughput instead of losing data.
