package com.cvnstack.service;

import com.cvnstack.error.ApiException;
import com.cvnstack.model.Entry;
import com.cvnstack.model.WebhookEvent;
import com.cvnstack.model.response.ServeNextResponse;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

/**
 * Selects a waiting entry and asks storage to claim it without an unconditional save.
 *
 * <p>AI-assisted.
 */
@Service
public class ServeNextService {

  private final WaitlistStorage storage;
  private final CacheStorage cache;
  private final CacheConsistencyService consistency;
  private final WebhookWorker webhooks;
  private final EntryRulesService rules;

  /**
   * Creates the service with the shared storage ports and ranking rules.
   *
   * @param storage waitlist and entry storage
   * @param cache waiting order, entry cache, and serve-next lock
   * @param consistency write-through update after the committed claim
   * @param rules shared ranking rules
   * @param webhooks callback dispatcher
   */
  public ServeNextService(
      @Lazy WaitlistStorage storage,
      CacheStorage cache,
      CacheConsistencyService consistency,
      EntryRulesService rules,
      WebhookWorker webhooks) {
    this.storage = storage;
    this.cache = cache;
    this.consistency = consistency;
    this.webhooks = webhooks;
    this.rules = rules;
  }

  /**
   * Calls the first available waiting entry in priority and insertion order.
   *
   * @param waitlistId waitlist to serve
   * @param clientInstance initiating client instance
   * @return selected entry, or empty when no waiting candidate can be claimed
   */
  public Optional<ServeNextResponse> serveNext(String waitlistId, String clientInstance) {
    storage.findWaitlistById(waitlistId)
        .orElseThrow(() -> ApiException.notFound("Waitlist does not exist"));

    boolean locked = cache.tryAcquireServeLock(waitlistId);
    try {
      List<Entry> waiting = rules.rankedWaiting(storage.findEntriesByWaitlistId(waitlistId));
      for (Entry candidate : waiting) {
        // The lock serializes callers; the conditional update still prevents a double claim.
        Optional<Entry> claimed = storage.callEntryIfWaiting(
            waitlistId, candidate.id(), Instant.now());
        if (claimed.isPresent()) {
          Entry called = claimed.get();
          webhooks.dispatchAfterCommit(new WebhookEvent(
              called.waitlistId(), called.id(), called.status().name(), clientInstance));
          consistency.writeThroughCalledEntry(waitlistId, called);
          return Optional.of(new ServeNextResponse(
              called.waitlistId(), called.id(), called.status(), called.priority(),
              called.clientInstance()));
        }
      }
      return Optional.empty();
    } finally {
      if (locked) {
        cache.releaseServeLock(waitlistId);
      }
    }
  }
}
