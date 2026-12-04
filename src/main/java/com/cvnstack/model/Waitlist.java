package com.cvnstack.model;

import java.util.Objects;

/**
 * Named waitlist with capacity, configured fallback, and cumulative service statistics.
 *
 * <p>AI-assisted.
 */
public final class Waitlist {

  private final String id;
  private final String name;
  private final int maxLength;
  private final int processingTimePerEntryMinutes;
  private final String clientInstance;
  private final long totalServedDurationMillis;
  private final long servedSampleCount;
  private final String webhookUrl;

  /**
   * Creates a waitlist value with a placeholder instance id for tests.
   *
   * @param id assigned waitlist identifier
   * @param name unique display name
   * @param maxLength maximum number of waiting entries allowed
   * @param processingTimePerEntryMinutes configured fallback minutes per entry
   */
  public Waitlist(
      final String id,
      final String name,
      final int maxLength,
      final int processingTimePerEntryMinutes) {
    this(id, name, maxLength, processingTimePerEntryMinutes, "test-instance");
  }

  /**
   * Creates a waitlist value including its creating client instance.
   *
   * @param id assigned waitlist identifier
   * @param name unique display name
   * @param maxLength maximum number of waiting entries allowed
   * @param processingTimePerEntryMinutes configured fallback minutes per entry
   * @param clientInstance creating client instance id
   */
  public Waitlist(
      final String id,
      final String name,
      final int maxLength,
      final int processingTimePerEntryMinutes,
      final String clientInstance) {
    this(id, name, maxLength, processingTimePerEntryMinutes, clientInstance, 0, 0);
  }

  /**
   * Creates a waitlist value with the service statistics recorded in storage.
   *
   * @param id assigned waitlist identifier
   * @param name unique display name
   * @param maxLength maximum active entries
   * @param processingTimePerEntryMinutes configured fallback minutes per entry
   * @param clientInstance creating client instance id
   * @param totalServedDurationMillis sum of valid service durations in milliseconds
   * @param servedSampleCount number of valid service durations
   */
  public Waitlist(
      final String id,
      final String name,
      final int maxLength,
      final int processingTimePerEntryMinutes,
      final String clientInstance,
      final long totalServedDurationMillis,
      final long servedSampleCount) {
    this(id, name, maxLength, processingTimePerEntryMinutes, clientInstance,
        totalServedDurationMillis, servedSampleCount, null);
  }

  /**
   * Creates a waitlist value with its stored service statistics and optional callback.
   *
   * @param id assigned waitlist identifier
   * @param name unique display name
   * @param maxLength maximum active entries
   * @param processingTimePerEntryMinutes configured fallback minutes per entry
   * @param clientInstance creating client instance id
   * @param totalServedDurationMillis sum of valid service durations in milliseconds
   * @param servedSampleCount number of valid service durations
   * @param webhookUrl registered callback, or null
   */
  public Waitlist(
      final String id,
      final String name,
      final int maxLength,
      final int processingTimePerEntryMinutes,
      final String clientInstance,
      final long totalServedDurationMillis,
      final long servedSampleCount,
      final String webhookUrl) {
    if (totalServedDurationMillis < 0 || servedSampleCount < 0) {
      throw new IllegalArgumentException("served duration and sample count must be nonnegative");
    }
    this.totalServedDurationMillis = totalServedDurationMillis;
    this.servedSampleCount = servedSampleCount;
    this.webhookUrl = webhookUrl;
    this.id = Objects.requireNonNull(id, "id");
    this.name = Objects.requireNonNull(name, "name");
    if (name.isBlank()) {
      throw new IllegalArgumentException("name must not be blank");
    }
    if (maxLength < 1) {
      throw new IllegalArgumentException("maxLength must be at least 1");
    }
    if (processingTimePerEntryMinutes <= 0) {
      throw new IllegalArgumentException("processingTimePerEntryMinutes must be positive");
    }
    this.maxLength = maxLength;
    this.processingTimePerEntryMinutes = processingTimePerEntryMinutes;
    this.clientInstance = Objects.requireNonNull(clientInstance, "clientInstance");
    if (clientInstance.isBlank()) {
      throw new IllegalArgumentException("clientInstance must not be blank");
    }
  }

  /**
   * Returns the waitlist identifier.
   *
   * @return id
   */
  public String id() {
    return id;
  }

  /**
   * Returns the unique waitlist name.
   *
   * @return name
   */
  public String name() {
    return name;
  }

  /**
   * Returns the maximum waiting capacity.
   *
   * @return max length
   */
  public int maxLength() {
    return maxLength;
  }

  /**
   * Returns configured fallback minutes per waiting entry ahead.
   *
   * @return processing time per entry in minutes
   */
  public int processingTimePerEntryMinutes() {
    return processingTimePerEntryMinutes;
  }

  /**
   * Returns the client instance that created this waitlist.
   *
   * @return client instance id
   */
  public String clientInstance() {
    return clientInstance;
  }

  /**
   * Returns the cumulative duration of valid samples.
   *
   * @return total duration in milliseconds
   */
  public long totalServedDurationMillis() {
    return totalServedDurationMillis;
  }

  /**
   * Returns the cumulative number of valid samples.
   *
   * @return sample count
   */
  public long servedSampleCount() {
    return servedSampleCount;
  }

  /**
   * Returns the registered callback URL.
   *
   * @return callback URL, or null
   */
  public String webhookUrl() {
    return webhookUrl;
  }

  @Override
  public boolean equals(final Object other) {
    if (this == other) {
      return true;
    }
    if (!(other instanceof Waitlist waitlist)) {
      return false;
    }
    return maxLength == waitlist.maxLength
        && processingTimePerEntryMinutes == waitlist.processingTimePerEntryMinutes
        && totalServedDurationMillis == waitlist.totalServedDurationMillis
        && servedSampleCount == waitlist.servedSampleCount
        && id.equals(waitlist.id)
        && name.equals(waitlist.name)
        && clientInstance.equals(waitlist.clientInstance)
        && Objects.equals(webhookUrl, waitlist.webhookUrl);
  }

  @Override
  public int hashCode() {
    return Objects.hash(id, name, maxLength, processingTimePerEntryMinutes, clientInstance,
        totalServedDurationMillis, servedSampleCount, webhookUrl);
  }
}
