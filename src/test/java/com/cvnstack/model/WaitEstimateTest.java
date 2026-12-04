package com.cvnstack.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

/**
 * Checks fallback, precision, and numeric limits for wait estimates.
 *
 * <p>AI-assisted.
 */
class WaitEstimateTest {

  @Test
  void usesFallbackWhenThereAreNoSamples() {
    assertEquals(10, estimate(2, 5, 0, 0));
  }

  @Test
  void usesCumulativeHistoryAndRoundsUpOnlyAtTheEnd() {
    assertEquals(3, estimate(4, 5, 45_000, 1));
    assertEquals(2, estimate(2, 5, 40_000, 1));
    assertEquals(2, estimate(3, 5, 80_000, 2));
    assertEquals(2, estimate(3, 5, 119_999, 3));
    assertEquals(1, estimate(3, 5, 60_000, 3));
    assertEquals(2, estimate(3, 5, 60_001, 3));
    assertEquals(0, estimate(2, 5, 0, 1));
  }

  @Test
  void returnsZeroForFirstAndEmptyForNonWaitingEntries() {
    assertEquals(0, estimate(0, 5, 40_000, 1));
    Waitlist waitlist = new Waitlist("id", "Support", 10, 5);
    assertTrue(WaitEstimate.minutes(OptionalInt.empty(), waitlist).isEmpty());
  }

  @Test
  void avoidsOverflowInIntermediateArithmeticAndCapsTheResult() {
    assertEquals(Integer.MAX_VALUE, estimate(2, Integer.MAX_VALUE, 0, 0));
    assertEquals(Integer.MAX_VALUE, estimate(2, 5, Long.MAX_VALUE, 1));
    assertEquals(1, estimate(2, 5, Long.MAX_VALUE, Long.MAX_VALUE));
  }

  @Test
  void rejectsNegativeEntriesAhead() {
    assertThrows(IllegalArgumentException.class, () -> estimate(-1, 5, 0, 0));
    assertThrows(IllegalArgumentException.class, () -> estimate(-1, 5, 40_000, 1));
  }

  private int estimate(int ahead, int fallback, long total, long count) {
    Waitlist waitlist = new Waitlist("id", "Support", 10, fallback, "client", total, count);
    return WaitEstimate.minutes(OptionalInt.of(ahead), waitlist).orElseThrow();
  }
}
