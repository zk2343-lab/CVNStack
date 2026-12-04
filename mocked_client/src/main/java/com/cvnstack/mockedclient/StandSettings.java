package com.cvnstack.mockedclient;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Map;

/**
 * Names this running copy of the client and says where it listens and what it calls.
 *
 * <p>AI-assisted.
 *
 * @param label short tag shown in the page, for example {@code Client A}
 * @param location where this copy runs, for example {@code GCP Cloud Run us-central1}
 * @param host address the stand binds to
 * @param upstreamLocked whether the page may not switch between local and cloud services
 * @param instanceId fixed instance id, or null to use the per-machine saved id
 * @param baseUrl explicit waitlist service origin, or null to use the mode default
 */
public record StandSettings(
    String label,
    String location,
    String host,
    boolean upstreamLocked,
    String instanceId,
    String baseUrl) {

  public static final String LOOPBACK_HOST = "127.0.0.1";

  /**
   * Settings for a stand that listens on loopback with no fixed identity.
   *
   * @return defaults used by tests and by a plain local run
   */
  public static StandSettings loopback() {
    return new StandSettings("local", "", LOOPBACK_HOST, false, null, null);
  }

  /**
   * Resolves settings. A command-line flag wins over its environment variable.
   *
   * @param options parsed command line
   * @param env environment variables
   * @param hostname machine name used when no label is given
   * @return resolved settings
   */
  public static StandSettings resolve(
      ClientOptions options, Map<String, String> env, String hostname) {
    String label = firstNonBlank(options.label(), env.get("CLIENT_LABEL"), hostname);
    String location = firstNonBlank(options.location(), env.get("CLIENT_LOCATION"));
    if (location == null) {
      location = "";
    }
    String host = firstNonBlank(options.host(), env.get("BIND_HOST"), LOOPBACK_HOST);
    boolean locked = options.lockUpstream() != null
        ? options.lockUpstream()
        : Boolean.parseBoolean(firstNonBlank(env.get("LOCK_UPSTREAM"), "false"));
    String instanceId = firstNonBlank(options.instanceId(), env.get("CLIENT_INSTANCE_ID"), null);
    String baseUrl = firstNonBlank(options.baseUrl(), env.get("UPSTREAM_URL"), null);
    return new StandSettings(label, location, host, locked, instanceId, baseUrl);
  }

  /**
   * Reads this machine's name without failing when it cannot be resolved.
   *
   * @return host name, or {@code this machine}
   */
  public static String machineName() {
    try {
      return InetAddress.getLocalHost().getHostName();
    } catch (UnknownHostException ex) {
      return "this machine";
    }
  }

  private static String firstNonBlank(String... values) {
    for (String value : values) {
      if (value != null && !value.isBlank()) {
        return value.trim();
      }
    }
    return null;
  }
}
