/**
 * BFF (back end for the front end): the public Submission API of the system.
 *
 * <p>It validates and normalizes a Message, assigns its Message ID and
 * publishes it to the broker, answering only after the broker confirms.
 * Contracts: {@code docs/specs.md} sections S1–S5.
 */
package br.com.lazarin.bff;
