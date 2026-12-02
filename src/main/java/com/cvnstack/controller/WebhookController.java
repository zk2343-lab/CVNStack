package com.cvnstack.controller;

import com.cvnstack.model.request.WebhookRequest;
import com.cvnstack.model.response.WebhookResponse;
import com.cvnstack.service.WaitlistWebhookService;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/** Registers a waitlist callback URL over HTTP. AI-assisted. */
@RestController
public class WebhookController {

  private final WaitlistWebhookService service;

  /** Creates the controller with the callback service.
   *
   * @param service callback registration service
   */
  public WebhookController(WaitlistWebhookService service) {
    this.service = service;
  }

  /** Saves the callback for an existing waitlist.
   *
   * @param waitlistId owning waitlist
   * @param clientInstance initiating client instance
   * @param request requested callback
   * @return saved registration
   */
  @PostMapping("/waitlists/{waitlistId}/webhooks")
  public WebhookResponse register(
      @PathVariable String waitlistId,
      @RequestHeader(value = ClientInstanceHeader.NAME, required = false) String clientInstance,
      @RequestBody WebhookRequest request) {
    ClientInstanceHeader.require(clientInstance);
    return service.register(waitlistId, request.url());
  }
}
