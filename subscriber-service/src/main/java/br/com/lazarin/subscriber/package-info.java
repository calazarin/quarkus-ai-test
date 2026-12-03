/**
 * Subscriber Service: receives each Delivery and records it as a CloudEvent
 * log line.
 *
 * <p>It is the only place in the system that builds CloudEvents, and it can
 * inject failures to exercise retries and dead-lettering. Contracts:
 * {@code docs/specs.md} sections S8–S10; decision:
 * {@code docs/adr/0002-cloudevents-only-in-subscriber.md}.
 *
 * <p>Layout: {@code api} (REST resource), {@code domain} (received Message)
 * and {@code infra} (CloudEvent logging, failure injection).
 */
package br.com.lazarin.subscriber;
