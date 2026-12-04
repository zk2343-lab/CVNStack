package com.cvnstack.mockedclient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/**
 * Checks command-line parsing for local and hosted modes.
 *
 * <p>AI-assisted.
 */
class ClientOptionsTest {

  @Test
  void defaultsToLocalPort() {
    ClientOptions options = ClientOptions.parse(new String[] {"health"});
    assertEquals("health", options.command());
    assertEquals(UpstreamSelector.LOCAL_MODE, options.mode());
    assertEquals(RestaurantServer.DEFAULT_PORT, options.listenPort());
    assertNull(options.baseUrl());
  }

  @Test
  void readsGcpModeAndCheckInPriority() {
    ClientOptions options = ClientOptions.parse(new String[] {
        "--mode", "gcp",
        "check-in",
        "--waitlist", "wl-1",
        "--name", "Rush",
        "--priority", "5"
    });
    assertEquals("gcp", options.mode());
    assertEquals("Rush", options.name());
    assertEquals(5, options.priority());
  }

  @Test
  void readsIdentityFlagsForADeployedCopy() {
    ClientOptions options = ClientOptions.parse(new String[] {
        "serve",
        "--host", "0.0.0.0",
        "--port", "8080",
        "--instance-id", "gcp-client-a",
        "--label", "Client A",
        "--location", "GCP us-central1",
        "--lock-upstream", "true"
    });
    assertEquals("0.0.0.0", options.host());
    assertEquals("gcp-client-a", options.instanceId());
    assertEquals("Client A", options.label());
    assertEquals("GCP us-central1", options.location());
    assertEquals(Boolean.TRUE, options.lockUpstream());
  }

  @Test
  void missingCommandFails() {
    assertThrows(IllegalArgumentException.class, () -> ClientOptions.parse(new String[] {}));
  }
}
