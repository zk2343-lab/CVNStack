package com.cvnstack.model;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Checks allowed and rejected status transitions.
 *
 * <p>AI-assisted.
 */
class EntryTransitionsTest {

  @Test
  void allowsWaitingToCalledAndCancelled() {
    assertTrue(EntryTransitions.isAllowed(EntryStatus.WAITING, EntryStatus.CALLED));
    assertTrue(EntryTransitions.isAllowed(EntryStatus.WAITING, EntryStatus.CANCELLED));
  }

  @Test
  void allowsCalledToServedAndCancelled() {
    assertTrue(EntryTransitions.isAllowed(EntryStatus.CALLED, EntryStatus.SERVED));
    assertTrue(EntryTransitions.isAllowed(EntryStatus.CALLED, EntryStatus.CANCELLED));
  }

  @ParameterizedTest
  @CsvSource({
      "WAITING,WAITING", "WAITING,SERVED", "CALLED,WAITING", "CALLED,CALLED",
      "SERVED,WAITING", "SERVED,CALLED", "SERVED,SERVED", "SERVED,CANCELLED",
      "CANCELLED,WAITING", "CANCELLED,CALLED", "CANCELLED,SERVED", "CANCELLED,CANCELLED"
  })
  void rejectsIllegalTransitions(EntryStatus from, EntryStatus to) {
    assertFalse(EntryTransitions.isAllowed(from, to));
  }

  @Test
  void priorityChangeOnlyWhileActive() {
    assertTrue(EntryTransitions.canChangePriority(EntryStatus.WAITING));
    assertTrue(EntryTransitions.canChangePriority(EntryStatus.CALLED));
    assertFalse(EntryTransitions.canChangePriority(EntryStatus.SERVED));
    assertFalse(EntryTransitions.canChangePriority(EntryStatus.CANCELLED));
  }
}
