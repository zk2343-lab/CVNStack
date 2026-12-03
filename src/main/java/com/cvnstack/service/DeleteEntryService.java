package com.cvnstack.service;

import com.cvnstack.error.ApiException;
import com.cvnstack.model.Entry;
import com.cvnstack.model.WebhookEvent;
import com.cvnstack.model.response.DeleteEntryResponse;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

/**
 * Removes an entry using the authoritative PostgreSQL delete result.
 *
 * <p>AI-assisted.
 */
@Service
public class DeleteEntryService {

  private final WaitlistStorage storage;
  private final CacheConsistencyService consistency;
  private final WebhookWorker webhooks;

  /**
   * Creates the entry removal service.
   *
   * @param storage persistent waitlist and entry storage
   * @param consistency PostgreSQL-then-Redis coordinator
   * @param webhooks callback dispatcher
   */
  public DeleteEntryService(
      @Lazy WaitlistStorage storage, CacheConsistencyService consistency, WebhookWorker webhooks) {
    this.storage = storage;
    this.consistency = consistency;
    this.webhooks = webhooks;
  }

  /**
   * Removes an entry or reports an unknown waitlist or entry.
   *
   * @param waitlistId owning waitlist id
   * @param entryId entry to remove
   * @param clientInstance initiating client instance
   * @return removal confirmation
   */
  public DeleteEntryResponse deleteEntry(String waitlistId, String entryId, String clientInstance) {
    storage.findWaitlistById(waitlistId)
        .orElseThrow(() -> ApiException.notFound("Waitlist does not exist"));
    Entry deleted = storage.deleteEntry(waitlistId, entryId)
        .orElseThrow(() -> ApiException.notFound("Entry does not exist"));
    webhooks.dispatchAfterCommit(new WebhookEvent(
        deleted.waitlistId(), deleted.id(), "DELETED", clientInstance));
    consistency.dropEntryAfterCommit(waitlistId, entryId);
    return new DeleteEntryResponse("Entry successfully removed", entryId, waitlistId);
  }
}
