package com.cvnstack.model;

import java.time.Instant;
import java.util.Objects;

/**
 * Single person or item on a waitlist.
 *
 * <p>AI-assisted.
 */
public final class Entry {

  /** Lowest urgency; used when the caller omits priority. */
  public static final int DEFAULT_PRIORITY = 1;

  /** Inclusive lower bound for priority. */
  public static final int MIN_PRIORITY = 1;

  /** Inclusive upper bound; most urgent. */
  public static final int MAX_PRIORITY = 5;

  private final String id;
  private final String waitlistId;
  private final String name;
  private final int priority;
  private final EntryStatus status;
  private final Instant insertedAt;
  private final Instant calledAt;
  private final Instant updatedAt;
  private final String clientInstance;
  private final Long serviceDurationMillis;

  /**
   * Creates an entry value.
   *
   * @param id assigned entry identifier
   * @param waitlistId owning waitlist identifier
   * @param name entry display name
   * @param priority urgency from {@link #MIN_PRIORITY} to {@link #MAX_PRIORITY}
   * @param status current lifecycle status
   * @param insertedAt insertion time used for tie-breaking
   */
  public Entry(
      final String id,
      final String waitlistId,
      final String name,
      final int priority,
      final EntryStatus status,
      final Instant insertedAt) {
    this(id, waitlistId, name, priority, status, insertedAt, null);
  }

  /**
   * Creates an entry value including its stored call timestamp.
   *
   * @param id assigned entry identifier
   * @param waitlistId owning waitlist identifier
   * @param name entry display name
   * @param priority urgency from MIN_PRIORITY to MAX_PRIORITY
   * @param status current lifecycle status
   * @param insertedAt insertion time used for tie-breaking
   * @param calledAt call time, or null when no call time is recorded
   */
  public Entry(
      final String id,
      final String waitlistId,
      final String name,
      final int priority,
      final EntryStatus status,
      final Instant insertedAt,
      final Instant calledAt) {
    this(id, waitlistId, name, priority, status, insertedAt, calledAt, null);
  }

  /**
   * Creates an entry including the database write timestamp.
   *
   * @param id assigned entry identifier
   * @param waitlistId owning waitlist identifier
   * @param name entry display name
   * @param priority urgency from MIN_PRIORITY to MAX_PRIORITY
   * @param status current lifecycle status
   * @param insertedAt business insertion time
   * @param calledAt supplied call time, or null
   * @param updatedAt database write time, or null before persistence
   */
  public Entry(
      final String id,
      final String waitlistId,
      final String name,
      final int priority,
      final EntryStatus status,
      final Instant insertedAt,
      final Instant calledAt,
      final Instant updatedAt) {
    this(id, waitlistId, name, priority, status, insertedAt, calledAt, updatedAt, "test-instance");
  }

  /**
   * Creates an entry including the creating client instance.
   *
   * @param id assigned entry identifier
   * @param waitlistId owning waitlist identifier
   * @param name entry display name
   * @param priority urgency from MIN_PRIORITY to MAX_PRIORITY
   * @param status current lifecycle status
   * @param insertedAt business insertion time
   * @param calledAt supplied call time, or null
   * @param updatedAt database write time, or null before persistence
   * @param clientInstance creating client instance id
   */
  public Entry(
      final String id,
      final String waitlistId,
      final String name,
      final int priority,
      final EntryStatus status,
      final Instant insertedAt,
      final Instant calledAt,
      final Instant updatedAt,
      final String clientInstance) {
    this(id, waitlistId, name, priority, status, insertedAt, calledAt, updatedAt, clientInstance,
        null);
  }

  /**
   * Creates an entry including its recorded service duration.
   *
   * @param id assigned entry identifier
   * @param waitlistId owning waitlist identifier
   * @param name entry display name
   * @param priority urgency tier
   * @param status current lifecycle status
   * @param insertedAt business insertion time
   * @param calledAt supplied call time, or null
   * @param updatedAt database write time, or null before persistence
   * @param clientInstance creating client instance id
   * @param serviceDurationMillis valid completed service duration, or null
   */
  public Entry(
      final String id,
      final String waitlistId,
      final String name,
      final int priority,
      final EntryStatus status,
      final Instant insertedAt,
      final Instant calledAt,
      final Instant updatedAt,
      final String clientInstance,
      final Long serviceDurationMillis) {
    if (serviceDurationMillis != null && serviceDurationMillis < 0) {
      throw new IllegalArgumentException("serviceDurationMillis must be nonnegative");
    }
    this.serviceDurationMillis = serviceDurationMillis;
    this.id = Objects.requireNonNull(id, "id");
    this.waitlistId = Objects.requireNonNull(waitlistId, "waitlistId");
    this.name = Objects.requireNonNull(name, "name");
    if (name.isBlank()) {
      throw new IllegalArgumentException("name must not be blank");
    }
    if (priority < MIN_PRIORITY || priority > MAX_PRIORITY) {
      throw new IllegalArgumentException(
          "priority must be between " + MIN_PRIORITY + " and " + MAX_PRIORITY);
    }
    this.priority = priority;
    this.status = Objects.requireNonNull(status, "status");
    this.insertedAt = Objects.requireNonNull(insertedAt, "insertedAt");
    this.calledAt = calledAt;
    this.updatedAt = updatedAt;
    this.clientInstance = Objects.requireNonNull(clientInstance, "clientInstance");
    if (clientInstance.isBlank()) {
      throw new IllegalArgumentException("clientInstance must not be blank");
    }
  }

  /**
   * Returns the entry identifier.
   *
   * @return id
   */
  public String id() {
    return id;
  }

  /**
   * Returns the owning waitlist identifier.
   *
   * @return waitlist id
   */
  public String waitlistId() {
    return waitlistId;
  }

  /**
   * Returns the entry display name.
   *
   * @return name
   */
  public String name() {
    return name;
  }

  /**
   * Returns the urgency tier; higher values are served sooner.
   *
   * @return priority
   */
  public int priority() {
    return priority;
  }

  /**
   * Returns the current lifecycle status.
   *
   * @return status
   */
  public EntryStatus status() {
    return status;
  }

  /**
   * Returns the insertion timestamp used when priorities tie.
   *
   * @return inserted at
   */
  public Instant insertedAt() {
    return insertedAt;
  }

  /**
   * Returns the stored call timestamp.
   *
   * @return call time, or null when no call time is recorded
   */
  public Instant calledAt() {
    return calledAt;
  }

  /**
   * Returns the last database write time, independently of insertion and call times.
   *
   * @return database timestamp, or null before persistence
   */
  public Instant updatedAt() {
    return updatedAt;
  }

  /**
   * Returns the client instance that created this entry.
   *
   * @return client instance id
   */
  public String clientInstance() {
    return clientInstance;
  }

  /**
   * Returns the recorded duration of completed service, or null when unavailable.
   *
   * @return service duration in milliseconds
   */
  public Long serviceDurationMillis() {
    return serviceDurationMillis;
  }

  /**
   * Returns a copy with a different status.
   *
   * @param newStatus replacement status
   * @return new entry value
   */
  public Entry withStatus(final EntryStatus newStatus) {
    return new Entry(
        id, waitlistId, name, priority, newStatus, insertedAt, calledAt, updatedAt,
        clientInstance, serviceDurationMillis);
  }

  /**
   * Returns a copy with a different priority.
   *
   * @param newPriority replacement priority
   * @return new entry value
   */
  public Entry withPriority(final int newPriority) {
    return new Entry(
        id, waitlistId, name, newPriority, status, insertedAt, calledAt, updatedAt,
        clientInstance, serviceDurationMillis);
  }

  @Override
  public boolean equals(final Object other) {
    if (this == other) {
      return true;
    }
    if (!(other instanceof Entry entry)) {
      return false;
    }
    return priority == entry.priority
        && id.equals(entry.id)
        && waitlistId.equals(entry.waitlistId)
        && name.equals(entry.name)
        && status == entry.status
        && insertedAt.equals(entry.insertedAt)
        && Objects.equals(calledAt, entry.calledAt)
        && Objects.equals(updatedAt, entry.updatedAt)
        && clientInstance.equals(entry.clientInstance)
        && Objects.equals(serviceDurationMillis, entry.serviceDurationMillis);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        id, waitlistId, name, priority, status, insertedAt, calledAt, updatedAt, clientInstance,
        serviceDurationMillis);
  }
}
