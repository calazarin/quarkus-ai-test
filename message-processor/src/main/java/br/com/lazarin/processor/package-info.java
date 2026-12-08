/**
 * Message Processor: records each submitted Message and delivers it to the
 * Subscriber, acknowledging the broker only after Delivery succeeds.
 *
 * <p>Retries failed Attempts and dead-letters a Message whose Delivery is
 * abandoned. Answers the status of a recorded Message over HTTP. Contracts:
 * {@code docs/specs.md} sections S5–S7 and S16;
 * decision: {@code docs/adr/0001-ack-after-delivery-retry-dlq.md}.
 *
 * <p>Layout: {@code api} (the HTTP status query and its error mapping),
 * {@code domain} (Message, Message status and Delivery outcome rules; no
 * broker, HTTP or database types) and {@code infra} (broker consumer, MongoDB
 * persistence, Subscriber HTTP client).
 */
package br.com.lazarin.processor;
