package com.cvnstack.model;

/** Describes a committed entry mutation for a callback receiver. AI-assisted. */
public record WebhookEvent(
    String waitlistId, String entryId, String status, String clientInstance) {}
