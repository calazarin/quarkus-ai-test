package br.com.lazarin.processor.domain;

/** Where a recorded Message stands in its lifecycle (see {@code GLOSSARY.md}). */
public enum MessageStatus {

    /** Recorded, not yet delivered. */
    RECEIVED,

    /** The Subscriber accepted it. */
    DELIVERED,

    /** Delivery abandoned. */
    FAILED
}
