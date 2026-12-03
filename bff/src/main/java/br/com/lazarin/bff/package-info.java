/**
 * BFF (back end for the front end): the public Submission API of the system.
 *
 * <p>It validates and normalizes a Message, assigns its Message ID and
 * publishes it to the broker, answering only after the broker confirms.
 * Contracts: {@code docs/specs.md} sections S1–S5.
 *
 * <p>Layout: {@code api} (REST resources and their DTOs), {@code domain}
 * (Message and its rules; no broker, HTTP or database types) and
 * {@code infra} (broker publishing).
 */
package br.com.lazarin.bff;
