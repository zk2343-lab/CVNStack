package com.cvnstack.model;

import java.math.BigInteger;
import java.util.OptionalInt;

/**
 * Estimates wait time from cumulative service history or the configured fallback.
 *
 * <p>AI-assisted.
 */
public final class WaitEstimate {

  private WaitEstimate() {}

  /**
   * Minutes until service for a waiting entry.
   *
   * <p>Rounds up after multiplying by entries ahead and caps the result at the
   * largest integer supported by the API.
   *
   * @param entriesAhead waiting entries ranked ahead of the target
   * @param waitlist source of completion history and configured fallback
   * @return estimated minutes, or empty when not applicable
   */
  public static OptionalInt minutes(
      final OptionalInt entriesAhead, final Waitlist waitlist) {
    if (entriesAhead.isEmpty()) {
      return OptionalInt.empty();
    }
    int ahead = entriesAhead.getAsInt();
    if (ahead < 0) {
      throw new IllegalArgumentException("entriesAhead must be nonnegative");
    }
    if (waitlist.servedSampleCount() == 0) {
      long minutes = (long) ahead * waitlist.processingTimePerEntryMinutes();
      return OptionalInt.of((int) Math.min(minutes, Integer.MAX_VALUE));
    }
    BigInteger numerator = BigInteger.valueOf(ahead)
        .multiply(BigInteger.valueOf(waitlist.totalServedDurationMillis()));
    BigInteger denominator = BigInteger.valueOf(waitlist.servedSampleCount())
        .multiply(BigInteger.valueOf(60_000));
    BigInteger minutes = numerator.add(denominator).subtract(BigInteger.ONE).divide(denominator);
    return OptionalInt.of(minutes.min(BigInteger.valueOf(Integer.MAX_VALUE)).intValueExact());
  }
}
