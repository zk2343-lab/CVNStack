package com.cvnstack.model.response;

/** Confirms the callback URL saved for a waitlist. AI-assisted. */
public record WebhookResponse(String waitlistId, String url) {}
