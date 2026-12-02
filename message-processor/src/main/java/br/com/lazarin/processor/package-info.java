/**
 * Message Processor: records each submitted Message and delivers it to the
 * Subscriber, acknowledging the broker only after Delivery succeeds.
 *
 * <p>Retries failed Attempts and dead-letters a Message whose Delivery is
 * abandoned. Contracts: {@code docs/specs.md} sections S5–S7;
 * decision: {@code docs/adr/0001-ack-after-delivery-retry-dlq.md}.
 *
 * <p>Layout: {@code domain} (Message, Message status and Delivery outcome
 * rules; no broker, HTTP or database types) and {@code infra} (broker
 * consumer, MongoDB persistence, Subscriber HTTP client).
 */
package br.com.lazarin.processor;
