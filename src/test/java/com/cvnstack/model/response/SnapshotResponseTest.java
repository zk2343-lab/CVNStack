package com.cvnstack.model.response;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.cvnstack.model.EntryStatus;
import com.cvnstack.model.response.StoreSnapshotResponse.EntrySnapshot;
import com.cvnstack.model.response.StoreSnapshotResponse.RedisSnapshot;
import com.cvnstack.model.response.StoreSnapshotResponse.WaitlistSnapshot;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Verifies that response snapshots own their ordered collections. AI-assisted. */
class SnapshotResponseTest {

  @Test
  void detailCopiesEntriesAndExposesReadOnlyList() {
    EntryResponse entry = new EntryResponse("wl", "e", EntryStatus.WAITING, 1, 1, 0, "client");
    List<EntryResponse> entries = new ArrayList<>(List.of(entry));
    WaitlistDetailResponse detail =
        new WaitlistDetailResponse("wl", "Desk", 10, 5, "client", entries);

    entries.clear();

    assertEquals(List.of(entry), detail.entries());
    assertThrows(UnsupportedOperationException.class, () -> detail.entries().clear());
  }

  @Test
  void storeSnapshotCopiesEachCollectionAndExposesReadOnlyLists() {
    WaitlistSnapshot waitlist = new WaitlistSnapshot("wl", "Desk", 10, 5);
    EntrySnapshot entry = new EntrySnapshot("e", "wl", "Alice", 1, "WAITING", "time", null, "time");
    RedisSnapshot key = new RedisSnapshot("cvnstack:key", "string", "value");
    List<WaitlistSnapshot> waitlists = new ArrayList<>(List.of(waitlist));
    List<EntrySnapshot> entries = new ArrayList<>(List.of(entry));
    List<RedisSnapshot> redis = new ArrayList<>(List.of(key));
    StoreSnapshotResponse snapshot = new StoreSnapshotResponse(waitlists, entries, redis);

    waitlists.clear();
    entries.clear();
    redis.clear();

    assertEquals(List.of(waitlist), snapshot.waitlists());
    assertEquals(List.of(entry), snapshot.entries());
    assertEquals(List.of(key), snapshot.redis());
    assertThrows(UnsupportedOperationException.class, () -> snapshot.waitlists().clear());
    assertThrows(UnsupportedOperationException.class, () -> snapshot.entries().clear());
    assertThrows(UnsupportedOperationException.class, () -> snapshot.redis().clear());
  }
}
