package com.cvnstack.service;

import com.cvnstack.error.ApiException;
import com.cvnstack.model.response.WebhookResponse;
import java.net.URI;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

/** Validates and saves waitlist callback registrations. AI-assisted. */
@Service
public class WaitlistWebhookService {

  private final WaitlistStorage storage;

  /** Creates the registration service with persistent storage.
   *
   * @param storage waitlist storage
   */
  public WaitlistWebhookService(@Lazy WaitlistStorage storage) {
    this.storage = storage;
  }

  /** Replaces the callback URL for a waitlist.
   *
   * @param waitlistId existing waitlist
   * @param url callback URL
   * @return saved registration
   */
  public WebhookResponse register(String waitlistId, String url) {
    parseUrl(url);
    return storage.updateWebhookUrl(waitlistId, url)
        .map(waitlist -> new WebhookResponse(waitlist.id(), waitlist.webhookUrl()))
        .orElseThrow(() -> ApiException.notFound("Waitlist does not exist"));
  }

  static URI parseUrl(String url) {
    if (url != null) {
      try {
        URI uri = URI.create(url);
        if (("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
            && uri.getHost() != null && uri.getUserInfo() == null && uri.getFragment() == null
            && uri.getPort() != 0 && uri.getPort() <= 65535) {
          return uri;
        }
      } catch (IllegalArgumentException exception) {
        throw ApiException.invalidRequest("Webhook URL must be a valid HTTP or HTTPS URL");
      }
    }
    throw ApiException.invalidRequest("Webhook URL must be a valid HTTP or HTTPS URL");
  }
}
