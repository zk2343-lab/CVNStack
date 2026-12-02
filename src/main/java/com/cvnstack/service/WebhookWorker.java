package com.cvnstack.service;

import com.cvnstack.model.Waitlist;
import com.cvnstack.model.WebhookEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Dispatches committed entry events to waitlist callbacks in the background. AI-assisted. */
@Component
public class WebhookWorker {

  private static final Logger LOGGER = LoggerFactory.getLogger(WebhookWorker.class);
  private static final Duration TIMEOUT = Duration.ofSeconds(5);

  private final WaitlistStorage storage;
  private final ObjectMapper mapper;
  private final boolean allowPrivateAddresses;
  private final HttpClient client = HttpClient.newBuilder()
      .connectTimeout(TIMEOUT)
      .followRedirects(HttpClient.Redirect.NEVER)
      .build();
  private final ExecutorService executor = new ThreadPoolExecutor(
      2, 2, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(128));

  /** Creates a worker using the application JSON mapper and callback settings.
   *
   * @param storage waitlist storage
   * @param mapper JSON serializer
   * @param allowPrivateAddresses permits private destinations in trusted environments
   */
  public WebhookWorker(
      @Lazy WaitlistStorage storage,
      ObjectMapper mapper,
      @Value("${cvnstack.webhooks.allow-private-addresses:false}") boolean allowPrivateAddresses) {
    this.storage = storage;
    this.mapper = mapper;
    this.allowPrivateAddresses = allowPrivateAddresses;
  }

  /** Queues delivery after commit, or immediately following an autocommitted write.
   *
   * @param event persisted mutation details
   */
  public void dispatchAfterCommit(WebhookEvent event) {
    if (TransactionSynchronizationManager.isActualTransactionActive()) {
      // The current JDBC writes use autocommit on the HTTP path.
      TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
        @Override
        public void afterCommit() {
          enqueue(event);
        }
      });
    } else {
      enqueue(event);
    }
  }

  private void enqueue(WebhookEvent event) {
    try {
      executor.execute(() -> deliver(event));
    } catch (RejectedExecutionException exception) {
      LOGGER.warn("Webhook queue rejected event for waitlist {}", event.waitlistId());
    }
  }

  private void deliver(WebhookEvent event) {
    try {
      String url = storage.findWaitlistById(event.waitlistId()).map(Waitlist::webhookUrl)
          .orElse(null);
      if (url == null) {
        return;
      }
      URI uri = WaitlistWebhookService.parseUrl(url);
      if (!allowPrivateAddresses) {
        requirePublicAddresses(uri.getHost());
      }
      HttpRequest request = HttpRequest.newBuilder(uri)
          .timeout(TIMEOUT)
          .header("Content-Type", "application/json")
          .POST(HttpRequest.BodyPublishers.ofByteArray(mapper.writeValueAsBytes(event)))
          .build();
      HttpResponse<InputStream> response = client.send(
          request, HttpResponse.BodyHandlers.ofInputStream());
      response.body().close();
      int status = response.statusCode();
      if (status < 200 || status >= 300) {
        LOGGER.warn("Webhook for waitlist {} returned HTTP {}", event.waitlistId(), status);
      }
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      LOGGER.warn("Webhook interrupted for waitlist {}", event.waitlistId());
    } catch (IOException | RuntimeException exception) {
      LOGGER.warn("Webhook failed for waitlist {} ({})",
          event.waitlistId(), exception.getClass().getSimpleName());
    }
  }

  private static void requirePublicAddresses(String host) throws IOException {
    for (InetAddress address : InetAddress.getAllByName(host)) {
      byte[] bytes = address.getAddress();
      int first = Byte.toUnsignedInt(bytes[0]);
      int second = Byte.toUnsignedInt(bytes[1]);
      boolean reserved = bytes.length == 4
          ? first == 0 || (first == 100 && second >= 64 && second <= 127) || first >= 224
          : first < 0x20 || first >= 0x40;
      if (reserved || address.isAnyLocalAddress() || address.isLoopbackAddress()
          || address.isLinkLocalAddress() || address.isSiteLocalAddress()
          || address.isMulticastAddress()) {
        throw new IOException("Webhook host resolves to a non-public address");
      }
    }
  }

  @PreDestroy
  void stop() {
    executor.shutdownNow();
    client.shutdownNow();
  }
}
