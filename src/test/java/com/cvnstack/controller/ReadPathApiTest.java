package com.cvnstack.controller;

import static com.cvnstack.ClientInstanceRequests.givenClient;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.cvnstack.model.Entry;
import com.cvnstack.model.EntryStatus;
import com.cvnstack.model.Waitlist;
import com.cvnstack.service.CacheStorage;
import com.cvnstack.service.WaitlistStorage;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * Checks GET and serve-next HTTP behavior with real PostgreSQL and Redis storage.
 *
 * <p>AI-assisted.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.autoconfigure.exclude=")
@Testcontainers
class ReadPathApiTest {

  private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");
  private static final Instant COMPLETED_AT = T0.plusSeconds(60);

  /** Supplies a deterministic service completion timestamp. */
  @TestConfiguration
  static class CompletionClockConfiguration {

    @Bean
    Clock completionClock() {
      return Clock.fixed(COMPLETED_AT, ZoneOffset.UTC);
    }
  }

  @Container
  private static final PostgreSQLContainer<?> POSTGRES =
      new PostgreSQLContainer<>("postgres:16-alpine");

  @Container
  private static final GenericContainer<?> REDIS =
      new GenericContainer<>(DockerImageName.parse("redis:7.4-alpine"))
          .withExposedPorts(6379);

  @LocalServerPort
  private int port;

  @Autowired
  private WaitlistStorage storage;

  @Autowired
  private CacheStorage cache;

  @Autowired
  private JdbcTemplate jdbc;

  @Autowired
  private StringRedisTemplate redis;

  private Waitlist waitlist;

  @DynamicPropertySource
  static void configureStores(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("spring.data.redis.host", REDIS::getHost);
    registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
  }

  @BeforeEach
  void setUp() {
    // Both stores belong only to this test class's temporary containers.
    jdbc.execute("TRUNCATE entries, waitlists");
    try (RedisConnection connection = redis.getConnectionFactory().getConnection()) {
      connection.serverCommands().flushDb();
    }
    waitlist = storage.saveWaitlist(new Waitlist(
        UUID.randomUUID().toString(), "Support", 10, 5));
  }

  // Exercises PostgreSQL and Redis.
  @Test
  void getWaitlistReturnsEntriesInRankOrder() {
    Entry normal = addEntry("Alice", 1, T0);
    Entry urgent = addEntry("Bob", 5, T0.plusSeconds(1));
    Entry called = addEntry("Carol", 3, T0.plusSeconds(2));
    storage.callEntryIfWaiting(waitlist.id(), called.id(), Instant.now());

    given().port(port)
        .when().get("/waitlists/{id}", waitlist.id())
        .then().statusCode(200)
        .body("id", equalTo(waitlist.id()))
        .body("name", equalTo("Support"))
        .body("entries.size()", equalTo(3))
        .body("entries[0].entryId", equalTo(urgent.id()))
        .body("entries[0].position", equalTo(1))
        .body("entries[1].entryId", equalTo(normal.id()))
        .body("entries[1].position", equalTo(2))
        .body("entries[2].entryId", equalTo(called.id()))
        .body("entries[2].status", equalTo("CALLED"))
        .body("entries[2].position", nullValue())
        .body("entries[2].estimatedWaitTimeMinutes", nullValue());
  }

  // Exercises completion accounting in PostgreSQL and Redis write-through and rebuild.
  @Test
  void completionChangesEstimatesOnEveryWaitingResponseIncludingCachedEntries() {
    Entry normal = addEntry("Alice", 1, T0);
    addEntry("Bob", 5, T0.plusSeconds(1));
    Entry waiting = addEntry("Carol", 3, T0);
    Entry called = storage.callEntryIfWaiting(
        waitlist.id(), waiting.id(), COMPLETED_AT.minusSeconds(40)).orElseThrow();
    String entryPath = "/waitlists/{id}/entries/{entryId}";

    givenClient(port).get(entryPath, waitlist.id(), normal.id())
        .then().statusCode(200).body("estimatedWaitTimeMinutes", equalTo(5));
    assertTrue(cache.findEntry(waitlist.id(), normal.id()).isPresent());

    String completion = """
        {"status":"SERVED"}
        """;
    for (int attempt = 0; attempt < 2; attempt++) {
      givenClient(port).contentType("application/json").body(completion)
          .patch(entryPath, waitlist.id(), called.id())
          .then().statusCode(200).body("status", equalTo("SERVED"))
          .body("position", nullValue()).body("estimatedWaitTimeMinutes", nullValue());
    }
    Waitlist completed = storage.findWaitlistById(waitlist.id()).orElseThrow();
    assertEquals(1, completed.servedSampleCount());
    assertEquals(40_000, completed.totalServedDurationMillis());
    Entry served = storage.findEntry(waitlist.id(), called.id()).orElseThrow();
    assertEquals(40_000L, served.serviceDurationMillis());
    assertEquals(served, cache.findEntry(waitlist.id(), called.id()).orElseThrow());

    givenClient(port).get(entryPath, waitlist.id(), normal.id())
        .then().statusCode(200).body("position", equalTo(2))
        .body("estimatedWaitTimeMinutes", equalTo(1));

    cache.invalidateWaitlist(waitlist.id());
    assertTrue(cache.findWaitingOrder(waitlist.id()).isEmpty());
    assertTrue(cache.findEntry(waitlist.id(), called.id()).isEmpty());
    givenClient(port).get(entryPath, waitlist.id(), called.id())
        .then().statusCode(200).body("status", equalTo("SERVED"))
        .body("estimatedWaitTimeMinutes", nullValue());
    assertEquals(served, cache.findEntry(waitlist.id(), called.id()).orElseThrow());
    givenClient(port).get(entryPath, waitlist.id(), normal.id())
        .then().statusCode(200).body("position", equalTo(2))
        .body("estimatedWaitTimeMinutes", equalTo(1));
    assertEquals(normal.id(), cache.findWaitingOrder(waitlist.id()).orElseThrow().getLast());

    givenClient(port).get("/waitlists/{id}", waitlist.id())
        .then().statusCode(200).body("processingTimePerEntryMinutes", equalTo(5))
        .body("entries[0].estimatedWaitTimeMinutes", equalTo(0))
        .body("entries[1].estimatedWaitTimeMinutes", equalTo(1))
        .body("entries[2].estimatedWaitTimeMinutes", nullValue());

    String createdId = givenClient(port).contentType("application/json").body("""
        {"name":"Dave"}
        """).post("/waitlists/{id}/entries", waitlist.id())
        .then().statusCode(200).body("position", equalTo(3))
        .body("estimatedWaitTimeMinutes", equalTo(2))
        .extract().path("entryId");
    givenClient(port).contentType("application/json").body("""
        {"priority":2}
        """).patch(entryPath, waitlist.id(), createdId)
        .then().statusCode(200).body("position", equalTo(2))
        .body("estimatedWaitTimeMinutes", equalTo(1));
  }

  // Exercises PostgreSQL and Redis.
  @Test

  void getWaitlistMissingReturns404() {
    given().port(port)
        .when().get("/waitlists/{id}", UUID.randomUUID().toString())
        .then().statusCode(404)
        .body("error", equalTo("NOT_FOUND"))
        .body("message", equalTo("Waitlist does not exist"));
  }

  // Exercises PostgreSQL and Redis.
  @Test
  void getWaitlistInvalidIdReturns400() {
    given().port(port)
        .when().get("/waitlists/{id}", "invalid-id")
        .then().statusCode(400)
        .body("error", equalTo("INVALID_REQUEST"));
  }

  // getEntry test
  // Exercises PostgreSQL and Redis.
  @Test
  void getWaitingEntries() {
    Entry normal = addEntry("Desktop", Entry.DEFAULT_PRIORITY, T0);
    Entry urgent = addEntry("ROBOT", 5, T0.plusSeconds(1));

    String firstResponse = given().port(port)
        .when().get("/waitlists/{id}/entries/{entryId}", waitlist.id(), normal.id())
        .then().statusCode(200)
        .body("waitlistId", equalTo(waitlist.id()))
        .body("entryId", equalTo(normal.id()))
        .body("status", equalTo("WAITING"))
        .body("priority", equalTo(Entry.DEFAULT_PRIORITY))
        .body("position", equalTo(2))
        .body("estimatedWaitTimeMinutes", equalTo(5))
        .extract().asString();

    given().port(port)
        .when().get("/waitlists/{id}/entries/{entryId}", waitlist.id(), normal.id())
        .then().statusCode(200)
        .body(equalTo(firstResponse));

    given().port(port)
        .when().get("/waitlists/{id}/entries/{entryId}", waitlist.id(), urgent.id())
        .then().statusCode(200)
        .body("entryId", equalTo(urgent.id()))
        .body("position", equalTo(1))
        .body("estimatedWaitTimeMinutes", equalTo(0));

    addEntry("Another urgent entry", 5, T0.plusSeconds(2));
    cache.invalidateWaitlist(waitlist.id());
    given().port(port)
        .when().get("/waitlists/{id}/entries/{entryId}", waitlist.id(), normal.id())
        .then().statusCode(200)
        .body("position", equalTo(3))
        .body("estimatedWaitTimeMinutes", equalTo(10));

    assertEquals(Optional.of(normal), storage.findEntry(waitlist.id(), normal.id()));
    assertEquals(Optional.of(urgent), storage.findEntry(waitlist.id(), urgent.id()));
  }

  // Exercises PostgreSQL and Redis.
  @ParameterizedTest
  @EnumSource(value = EntryStatus.class, names = {"CALLED", "SERVED", "CANCELLED"})
  void getNonWaitingEntry(EntryStatus status) {
    Entry entry = storage.saveEntry(new Entry(
        UUID.randomUUID().toString(), waitlist.id(), "Desktop", 1, status,
        T0, T0.plusSeconds(60)));

    given().port(port)
        .when().get("/waitlists/{id}/entries/{entryId}", waitlist.id(), entry.id())
        .then().statusCode(200)
        .body("status", equalTo(status.name()))
        .body("position", nullValue())
        .body("estimatedWaitTimeMinutes", nullValue());

    assertEquals(Optional.of(entry), storage.findEntry(waitlist.id(), entry.id()));
  }

  // Exercises PostgreSQL and Redis.
  @Test
  void getMissingWaitlist() {
    given().port(port)
        .when().get("/waitlists/{id}/entries/{entryId}",
            UUID.randomUUID().toString(), UUID.randomUUID().toString())
        .then().statusCode(404)
        .body("error", equalTo("NOT_FOUND"));
  }

  // Exercises PostgreSQL and Redis.
  @Test
  void getMissingEntry() {
    given().port(port)
        .when().get("/waitlists/{id}/entries/{entryId}",
            waitlist.id(), UUID.randomUUID().toString())
        .then().statusCode(404)
        .body("error", equalTo("NOT_FOUND"));
  }

  // Exercises PostgreSQL and Redis.
  @Test
  void getEntryFromAnotherWaitlist() {
    Entry entry = addEntry("Desktop", 1, T0);
    Waitlist other = storage.saveWaitlist(new Waitlist(
        UUID.randomUUID().toString(), "Other", 10, 5));

    given().port(port)
        .when().get("/waitlists/{id}/entries/{entryId}", other.id(), entry.id())
        .then().statusCode(404)
        .body("error", equalTo("NOT_FOUND"));

    assertEquals(Optional.of(entry), storage.findEntry(waitlist.id(), entry.id()));
  }

  // Exercises PostgreSQL and Redis.
  @Test
  void getEntryWithInvalidIds() {
    given().port(port)
        .when().get("/waitlists/{id}/entries/{entryId}",
            "invalid-id", UUID.randomUUID().toString())
        .then().statusCode(400)
        .body("error", equalTo("INVALID_REQUEST"));

    given().port(port)
        .when().get("/waitlists/{id}/entries/{entryId}", waitlist.id(), "invalid-id")
        .then().statusCode(400)
        .body("error", equalTo("INVALID_REQUEST"));
  }

  // serveNext test
  // Exercises PostgreSQL and Redis.
  @Test
  void serveNextUpdatesDatabaseAndWritesCacheThrough() {
    Entry normal = addEntry("Desktop", 1, T0);
    Entry urgent = addEntry("ROBOT", 5, T0.plusSeconds(1));
    cache.putEntry(normal);
    cache.putEntry(urgent);
    cache.replaceWaitingOrder(waitlist.id(), List.of(urgent.id(), normal.id()));
    assertEquals(Optional.of(urgent), cache.findEntry(waitlist.id(), urgent.id()));
    assertEquals(Optional.of(List.of(urgent.id(), normal.id())),
        cache.findWaitingOrder(waitlist.id()));

    givenClient(port)
        .when().post("/waitlists/{id}/serve-next", waitlist.id())
        .then().statusCode(200)
        .body("waitlistId", equalTo(waitlist.id()))
        .body("entryId", equalTo(urgent.id()))
        .body("status", equalTo("CALLED"))
        .body("priority", equalTo(5));

    Entry called = storage.findEntry(waitlist.id(), urgent.id()).orElseThrow();
    assertEquals(EntryStatus.CALLED, called.status());
    assertNotNull(called.calledAt());
    assertNotNull(called.updatedAt());
    assertEquals(urgent.insertedAt(), called.insertedAt());
    assertFalse(called.updatedAt().isBefore(urgent.updatedAt()));
    assertEquals(Optional.of(List.of(normal.id())), cache.findWaitingOrder(waitlist.id()));
    assertEquals(EntryStatus.CALLED,
        cache.findEntry(waitlist.id(), urgent.id()).orElseThrow().status());
    assertEquals(Optional.of(normal), cache.findEntry(waitlist.id(), normal.id()));

    given().port(port)
        .when().get("/waitlists/{id}/entries/{entryId}", waitlist.id(), normal.id())
        .then().statusCode(200)
        .body("position", equalTo(1))
        .body("estimatedWaitTimeMinutes", equalTo(0));
  }

  // Exercises PostgreSQL and Redis.
  @Test
  void serveNextUsesInsertionOrderForEqualPriority() {
    Entry late = addEntry("Late", 3, T0.plusSeconds(1));
    Entry early = addEntry("Early", 3, T0);

    givenClient(port)
        .when().post("/waitlists/{id}/serve-next", waitlist.id())
        .then().statusCode(200)
        .body("entryId", equalTo(early.id()));

    givenClient(port)
        .when().post("/waitlists/{id}/serve-next", waitlist.id())
        .then().statusCode(200)
        .body("entryId", equalTo(late.id()));

    givenClient(port)
        .when().post("/waitlists/{id}/serve-next", waitlist.id())
        .then().statusCode(204)
        .body(equalTo(""));

    assertEquals(EntryStatus.CALLED,
        storage.findEntry(waitlist.id(), early.id()).orElseThrow().status());
    assertEquals(EntryStatus.CALLED,
        storage.findEntry(waitlist.id(), late.id()).orElseThrow().status());
    assertEquals(0, storage.countWaitingEntries(waitlist.id()));
  }

  // Exercises PostgreSQL and Redis.
  @Test
  void serveNextOnEmptyWaitlist() {
    cache.replaceWaitingOrder(waitlist.id(), List.of());

    givenClient(port)
        .when().post("/waitlists/{id}/serve-next", waitlist.id())
        .then().statusCode(204)
        .body(equalTo(""));

    assertTrue(storage.findEntriesByWaitlistId(waitlist.id()).isEmpty());
    assertEquals(Optional.of(List.of()), cache.findWaitingOrder(waitlist.id()));
  }

  // Exercises PostgreSQL and Redis.
  @Test
  void serveNextOnMissingWaitlist() {
    givenClient(port)
        .when().post("/waitlists/{id}/serve-next", UUID.randomUUID().toString())
        .then().statusCode(404)
        .body("error", equalTo("NOT_FOUND"));
  }

  // Exercises PostgreSQL and Redis.
  @Test
  void serveNextWithInvalidId() {
    givenClient(port)
        .when().post("/waitlists/{id}/serve-next", "invalid-id")
        .then().statusCode(400)
        .body("error", equalTo("INVALID_REQUEST"));
  }

  private Entry addEntry(String name, int priority, Instant insertedAt) {
    return storage.saveEntry(new Entry(
        UUID.randomUUID().toString(), waitlist.id(), name, priority,
        EntryStatus.WAITING, insertedAt));
  }
}
