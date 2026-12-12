# Wait between Attempts in delayed retry queues, not in the Processor

Supersedes the retry part of [ADR-0001](0001-ack-after-delivery-retry-dlq.md). Its acknowledgement and dead-letter decisions stand.

A failed Attempt at Delivery is retried after a backoff of 1 s, 2 s and 4 s, with jitter. Retrying in the Processor (MicroProfile Fault Tolerance `@Retry`, scheduled) held the Message's prefetch slot for the whole backoff, and kept its attempt count in memory, so a crash between Attempts lost it. The Processor now publishes a copy of the Message to a retry queue for each base delay. The broker holds the copy for the delay, then dead-letters it back to the messages exchange. The copy carries the Attempts made so far in an `x-attempts` header. The original is acknowledged only after the broker confirms the copy, so a Message is never lost between Attempts.

## Considered Options

- **Keep the in-process `@Retry` (ADR-0001).** Rejected: a Message in backoff holds a prefetch slot, and the attempt count is lost on a crash. Acceptable only while the backoff is a few seconds at most, which is the case here; the change is made because the roadmap asks for it and the count survives a crash now.
- **One retry queue with a per-message expiration.** Rejected: messages expire only at the head of the queue, so a short wait can queue behind a long one. One queue per base delay keeps each queue in order, with the jitter as the only lateness.
- **One fixed-TTL retry queue, with the Message cycling through it until its delay has passed.** Rejected: every wait of 2 s or 4 s takes two or four trips through the Processor's queue, and each trip is a consume and a publish.
- **Retry by `nack` without requeue, letting the dead-letter exchange route it to a retry queue.** Rejected: the Processor's queue has one dead-letter exchange, so a final failure would be routed the same way as a retry. A final failure can only go to the DLQ by a publish of its own.
- **Declare the retry queues outside the Processor (compose definitions file, Dev Services only).** Rejected: the Processor already declares its own topology (design §3), and a deployment without the definitions file would silently lose retry copies. The Processor declares the queues at start-up and does not start without them.

## Consequences

- New topology: exchange `messages.retry`, one durable queue per base delay (`message-processor.retry-1000`, `-2000`, `-4000`), dead-lettering back to `messages`. The queue name carries the delay, so changing the backoff creates new queues and leaves the old ones in place. Old queues must then be deleted by hand.
- A retry copy waits in the broker, so a Message in backoff holds no worker thread and no prefetch slot. It is durable and survives a Processor restart.
- Jitter is the random part of a copy's time-to-live. Copies in one queue share a base delay, so a copy can wait behind an earlier one for at most the jitter.
- The Processor publishes: the retry channel uses publisher confirms, and a copy that cannot be published ends the Delivery as abandoned, so the Message is dead-lettered rather than lost.
- Redrive (S17) removes the `x-attempts` header, so a redriven Message starts a new Delivery.
- Delivery is still at-least-once. A copy that is redelivered after a crash may repeat an Attempt.
