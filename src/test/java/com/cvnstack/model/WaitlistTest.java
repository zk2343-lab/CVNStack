package com.cvnstack.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Checks positive capacity and processing-time invariants on waitlists.
 *
 * <p>AI-assisted.
 */
class WaitlistTest {

  @ParameterizedTest
  @CsvSource({
      "other, Support, 10, 5, client, 12, 2, https://example.com",
      "id, Other, 10, 5, client, 12, 2, https://example.com",
      "id, Support, 11, 5, client, 12, 2, https://example.com",
      "id, Support, 10, 6, client, 12, 2, https://example.com",
      "id, Support, 10, 5, other, 12, 2, https://example.com",
      "id, Support, 10, 5, client, 13, 2, https://example.com",
      "id, Support, 10, 5, client, 12, 3, https://example.com",
      "id, Support, 10, 5, client, 12, 2, https://example.org"
  })
  void equalityUsesEveryStoredField(
      String id, String name, int capacity, int minutes, String client,
      long duration, long count, String webhook) {
    Waitlist original = new Waitlist("id", "Support", 10, 5, "client", 12, 2,
        "https://example.com");
    assertNotEquals(original,
        new Waitlist(id, name, capacity, minutes, client, duration, count, webhook));
  }

  @Test
  void rejectsBlankNamesAndClientIdentifiers() {
    assertThrows(IllegalArgumentException.class, () -> new Waitlist("id", " ", 10, 5));
    assertThrows(IllegalArgumentException.class, () -> new Waitlist("id", "Support", 10, 5, " "));
  }

  @ParameterizedTest
  @ValueSource(ints = {0, -1})
  void rejectsNonPositiveProcessingTime(int minutes) {
    IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
        () -> new Waitlist("id", "Support", 10, minutes));
    assertEquals("processingTimePerEntryMinutes must be positive", exception.getMessage());
  }

  @ParameterizedTest
  @ValueSource(ints = {0, -1})
  void rejectsNonPositiveCapacity(int capacity) {
    assertThrows(IllegalArgumentException.class,
        () -> new Waitlist("id", "Support", capacity, 5));
  }

  @ParameterizedTest
  @CsvSource({"-1, 0", "0, -1"})
  void rejectsNegativeServedStatistics(long duration, long count) {
    assertThrows(IllegalArgumentException.class,
        () -> new Waitlist("id", "Support", 10, 5, "client", duration, count));
  }

  @Test
  void acceptsPositiveSettings() {
    Waitlist waitlist = new Waitlist("id", "Support", 1, 1);
    assertEquals(1, waitlist.maxLength());
    assertEquals(1, waitlist.processingTimePerEntryMinutes());
  }
}
