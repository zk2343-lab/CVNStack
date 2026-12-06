package com.cvnstack.controller;

import static com.cvnstack.ClientInstanceRequests.HEADER;
import static com.cvnstack.ClientInstanceRequests.VALUE;
import static com.cvnstack.ClientInstanceRequests.givenClient;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.cvnstack.model.Waitlist;
import com.cvnstack.service.CacheStorage;
import com.cvnstack.service.DeleteEntryService;
import com.cvnstack.service.WaitlistStorage;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import io.restassured.http.ContentType;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Exercises webhook registration and committed mutations against PostgreSQL. AI-assisted. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.autoconfigure.exclude=",
      "cvnstack.webhooks.allow-private-addresses=true"
    })
@Testcontainers
class WebhookApiTest {

  @Container
  private static final PostgreSQLContainer<?> POSTGRES =
      new PostgreSQLContainer<>("postgres:16-alpine");

  @LocalServerPort
  private int port;

  @Autowired
  private WaitlistStorage storage;

  @Autowired
  private ObjectMapper mapper;

  @Autowired
  private DeleteEntryService deletion;

  @Autowired
  private TransactionTemplate transactions;

  @MockitoBean
  private CacheStorage cache;

  private final BlockingQueue<Map<String, String>> events = new LinkedBlockingQueue<>();
  private HttpServer callback;
  private String waitlistId;
  private String url;

  @DynamicPropertySource
  static void configureDatabase(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
  }

  @BeforeEach
  void setUp() throws IOException {
    callback = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    callback.createContext("/", exchange -> {
      try (exchange) {
        Map<String, String> event = mapper.readValue(
            exchange.getRequestBody(), new TypeReference<>() {});
        boolean jsonPost = "POST".equals(exchange.getRequestMethod())
            && "application/json".equals(exchange.getRequestHeaders().getFirst("Content-Type"));
        int status = exchange.getRequestURI().getPath().equals("/failure") ? 503 : 204;
        exchange.sendResponseHeaders(jsonPost ? status : 400, -1);
        events.add(jsonPost ? event : Map.of());
      }
    });
    callback.start();
    url = "http://127.0.0.1:" + callback.getAddress().getPort();
    waitlistId = UUID.randomUUID().toString();
    storage.saveWaitlist(new Waitlist(waitlistId, waitlistId, 10, 5));
  }

  @AfterEach
  void stopCallback() {
    if (callback != null) {
      callback.stop(0);
    }
  }

  // Exercises PostgreSQL callback registration.
  @Test
  void registrationReplacesUrlAndRejectsInvalidRequests() {
    register(url);
    register(url + "/replacement");
    assertEquals(url + "/replacement", storage.findWaitlistById(waitlistId)
        .orElseThrow().webhookUrl());

    for (String invalid : new String[] {"ftp://example.test/a", "http://", "http://bad host"}) {
      givenClient(port).contentType(ContentType.JSON).body(Map.of("url", invalid))
          .post("/waitlists/{id}/webhooks", waitlistId)
          .then().statusCode(400).body("error", equalTo("INVALID_REQUEST"));
    }
    for (String body : new String[] {"{}", "{\"url\":null}", "{\"url\":\"\"}", "{\"url\":\" \"}"}) {
      givenClient(port).contentType(ContentType.JSON).body(body)
          .post("/waitlists/{id}/webhooks", waitlistId)
          .then().statusCode(400).body("error", equalTo("INVALID_REQUEST"));
    }
    assertEquals(url + "/replacement", storage.findWaitlistById(waitlistId)
        .orElseThrow().webhookUrl());

    givenClient(port).contentType(ContentType.JSON).body(Map.of("url", url))
        .post("/waitlists/{id}/webhooks", UUID.randomUUID())
        .then().statusCode(404).body("error", equalTo("NOT_FOUND"));
  }

  // Exercises PostgreSQL and the local HTTP receiver.
  @Test
  void committedMutationsDeliverExactlyTheEventFields() throws InterruptedException {
    register(url);
    String entryId = addEntry();
    patch(entryId, Map.of("priority", 5), 200);
    expectEvent(entryId, "WAITING");
    assertEquals(5, storage.findEntry(waitlistId, entryId).orElseThrow().priority());

    givenClient(port).post("/waitlists/{id}/serve-next", waitlistId)
        .then().statusCode(200).body("entryId", equalTo(entryId));
    expectEvent(entryId, "CALLED");
    patch(entryId, Map.of("status", "SERVED"), 200);
    expectEvent(entryId, "SERVED");

    givenClient(port).delete("/waitlists/{id}/entries/{entry}", waitlistId, entryId)
        .then().statusCode(200);
    expectEvent(entryId, "DELETED");
    assertNull(storage.findEntry(waitlistId, entryId).orElse(null));
    assertNull(events.poll(500, TimeUnit.MILLISECONDS));
  }

  // Exercises PostgreSQL and the local HTTP receiver.
  @Test
  void receiverFailureLeavesMutationSuccessful() throws InterruptedException {
    register(url + "/failure");
    String entryId = addEntry();
    givenClient(port).post("/waitlists/{id}/serve-next", waitlistId)
        .then().statusCode(200).body("status", equalTo("CALLED"));
    expectEvent(entryId, "CALLED");
    assertEquals("CALLED", storage.findEntry(waitlistId, entryId).orElseThrow().status().name());
    assertNull(events.poll(500, TimeUnit.MILLISECONDS));
  }

  // Exercises PostgreSQL and the local HTTP receiver.
  @Test
  void emptyNoOpInvalidAndMissingMutationsEmitNothing() throws InterruptedException {
    register(url);
    givenClient(port).post("/waitlists/{id}/serve-next", waitlistId).then().statusCode(204);
    String entryId = addEntry();
    patch(entryId, Map.of("priority", 1), 200);
    patch(entryId, Map.of("status", "SERVED"), 400);
    String missing = UUID.randomUUID().toString();
    patch(missing, Map.of("priority", 5), 404);
    givenClient(port).delete("/waitlists/{id}/entries/{entry}", waitlistId, missing)
        .then().statusCode(404);
    assertNull(events.poll(500, TimeUnit.MILLISECONDS));
  }

  // Exercises PostgreSQL and the local HTTP receiver.
  @Test
  void rolledBackDeleteEmitsNothing() throws InterruptedException {
    register(url);
    String entryId = addEntry();
    transactions.executeWithoutResult(transaction -> {
      deletion.deleteEntry(waitlistId, entryId, VALUE);
      transaction.setRollbackOnly();
    });

    assertNotNull(storage.findEntry(waitlistId, entryId).orElse(null));
    assertNull(events.poll(500, TimeUnit.MILLISECONDS));
  }

  private void register(String destination) {
    givenClient(port).contentType(ContentType.JSON).body(Map.of("url", destination))
        .post("/waitlists/{id}/webhooks", waitlistId)
        .then().statusCode(200).body("waitlistId", equalTo(waitlistId))
        .body("url", equalTo(destination)).body("size()", equalTo(2));
  }

  private String addEntry() {
    return given().port(port).header(HEADER, "entry-creator")
        .contentType(ContentType.JSON).body(Map.of("name", "Alice"))
        .post("/waitlists/{id}/entries", waitlistId)
        .then().statusCode(200).extract().path("entryId");
  }

  private void patch(String entryId, Map<String, ?> fields, int status) {
    givenClient(port).contentType(ContentType.JSON).body(fields)
        .patch("/waitlists/{id}/entries/{entry}", waitlistId, entryId)
        .then().statusCode(status);
  }

  private void expectEvent(String entryId, String status) throws InterruptedException {
    Map<String, String> event = events.poll(5, TimeUnit.SECONDS);
    assertNotNull(event, "expected webhook");
    assertEquals(Map.of("waitlistId", waitlistId, "entryId", entryId, "status", status,
        "clientInstance", VALUE), event);
  }
}
