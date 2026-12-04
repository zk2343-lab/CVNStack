package com.cvnstack.mockedclient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Checks how a copy of the client gets its label, bind address, and fixed identity.
 *
 * <p>AI-assisted.
 */
class StandSettingsTest {

  @Test
  void aPlainRunUsesLoopbackAndTheMachineName() {
    StandSettings settings = StandSettings.resolve(
        ClientOptions.parse(new String[] {"serve"}), Map.of(), "laptop-7");
    assertEquals("laptop-7", settings.label());
    assertEquals("", settings.location());
    assertEquals("127.0.0.1", settings.host());
    assertFalse(settings.upstreamLocked());
    assertNull(settings.instanceId());
    assertNull(settings.baseUrl());
  }

  @Test
  void environmentNamesADeployedCopy() {
    Map<String, String> env = Map.of(
        "CLIENT_LABEL", "Client B",
        "CLIENT_LOCATION", "GCP us-east1",
        "BIND_HOST", "0.0.0.0",
        "LOCK_UPSTREAM", "true",
        "CLIENT_INSTANCE_ID", "gcp-client-b",
        "UPSTREAM_URL", "https://service.example");
    StandSettings settings = StandSettings.resolve(
        ClientOptions.parse(new String[] {"serve"}), env, "ignored");
    assertEquals("Client B", settings.label());
    assertEquals("GCP us-east1", settings.location());
    assertEquals("0.0.0.0", settings.host());
    assertTrue(settings.upstreamLocked());
    assertEquals("gcp-client-b", settings.instanceId());
    assertEquals("https://service.example", settings.baseUrl());
  }

  @Test
  void flagsWinOverEnvironment() {
    ClientOptions options = ClientOptions.parse(new String[] {
        "serve", "--label", "Flag", "--lock-upstream", "false", "--instance-id", "from-flag"});
    Map<String, String> env = Map.of(
        "CLIENT_LABEL", "Env", "LOCK_UPSTREAM", "true", "CLIENT_INSTANCE_ID", "from-env");
    StandSettings settings = StandSettings.resolve(options, env, "host");
    assertEquals("Flag", settings.label());
    assertFalse(settings.upstreamLocked());
    assertEquals("from-flag", settings.instanceId());
  }
}
