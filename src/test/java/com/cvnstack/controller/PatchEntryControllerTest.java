package com.cvnstack.controller;

import static com.cvnstack.ClientInstanceRequests.givenClient;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.cvnstack.model.Entry;
import com.cvnstack.model.EntryStatus;
import com.cvnstack.model.Waitlist;
import com.cvnstack.service.CacheStorage;
import com.cvnstack.service.WaitlistStorage;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Checks PATCH HTTP behavior through the real controller and service with mocked storage.
 *
 * <p>AI-assisted.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PatchEntryControllerTest {

  @LocalServerPort
  private int port;
  @MockitoBean
  private WaitlistStorage storage;
  @MockitoBean
  private CacheStorage cache;

  private final Instant timestamp = Instant.parse("2020-01-01T00:00:00Z");
  private final Entry current = new Entry("e", "wl", "Alice", 1, EntryStatus.WAITING,
      timestamp, null, timestamp);

  @BeforeEach
  void setup() {
    when(storage.findWaitlistById("wl"))
        .thenReturn(Optional.of(new Waitlist("wl", "Support", 10, 5)));
    when(storage.findEntry("wl", "e")).thenReturn(Optional.of(current));
    when(storage.updateEntryIfUnchanged(any(), any())).thenAnswer(call -> {
      Entry desired = call.getArgument(0);
      return Optional.of(new Entry(desired.id(), desired.waitlistId(), desired.name(),
          desired.priority(), desired.status(), desired.insertedAt(), desired.calledAt(),
          timestamp.plusSeconds(20)));
    });
    when(storage.findEntriesByWaitlistId("wl")).thenReturn(List.of(current));
  }

  @AfterEach
  void noUnconditionalInsert() {
    verify(storage, never()).saveEntry(any());
  }

  @ParameterizedTest
  @ValueSource(strings = {"2", "4", "5", "\"5\""})
  void priorityOnlyReturnsDerivedRankingAndStoredTimestamp(String priority) {
    int expectedPriority = Integer.parseInt(priority.replace("\"", ""));
    givenClient(port).contentType("application/json").body("{\"priority\":" + priority + "}")
        .patch("/waitlists/wl/entries/e").then().statusCode(200)
        .body("priority", equalTo(expectedPriority)).body("status", equalTo("WAITING"))
        .body("updatedAt", equalTo(timestamp.plusSeconds(20).toString()))
        .body("position", equalTo(1)).body("estimatedWaitTimeMinutes", equalTo(0))
        .body("clientInstance", equalTo("test-instance"))
        .body("size()", equalTo(8));
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', value = {"{\"status\":\"CALLED\"}|1",
      "{\"status\":\"CALLED\",\"priority\":null}|1", "{\"status\":\"CALLED\",\"priority\":5}|5"})
  void statusAndBothReturnNullWaitingInformation(String body, int priority) {
    givenClient(port).contentType("application/json").body(body)
        .patch("/waitlists/wl/entries/e").then().statusCode(200)
        .body("status", equalTo("CALLED")).body("priority", equalTo(priority))
        .body("position", nullValue()).body("estimatedWaitTimeMinutes", nullValue());
  }

  @ParameterizedTest
  @ValueSource(strings = {"5.9", "4.5", "5.0", "5e0"})
  void floatingPointPriorityReturns400BeforePersistence(String priority) {
    givenClient(port).contentType("application/json").body("{\"priority\":" + priority + "}")
        .patch("/waitlists/wl/entries/e").then().statusCode(400);
    verifyNoInteractions(storage, cache);
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', value = {
      "''|false", "{}|true", "null|false", "{\"status\":null,\"priority\":null}|true",
      "{\"priority\":-1}|true", "{\"priority\":0}|true", "{\"priority\":6}|true", "{|false",
      "{\"status\":\"QUEUED\"}|false", "{\"priority\":\"abc\"}|false",
      "{\"status\":\"CALLED\",\"priority\":6}|true",
      "{\"status\":\"QUEUED\",\"priority\":2}|false"
  })
  void invalidRequestsReturn400WithoutMutation(String body, boolean applicationError) {
    var response = givenClient(port).contentType("application/json").body(body)
        .patch("/waitlists/wl/entries/e").then().statusCode(400);
    if (applicationError) {
      response.body("error", equalTo("INVALID_REQUEST"));
    } else {
      response.body("path", equalTo("/waitlists/wl/entries/e"));
    }
    verifyNoInteractions(storage, cache);
  }

  @Test
  void missingWaitlistReturns404() {
    when(storage.findWaitlistById("wl")).thenReturn(Optional.empty());
    patchPriority(404);
  }

  @Test
  void missingEntryReturns404() {
    when(storage.findEntry("wl", "e")).thenReturn(Optional.empty());
    patchPriority(404);
  }

  @ParameterizedTest
  @ValueSource(strings = {"{\"status\":\"WAITING\"}", "{\"priority\":1}",
      "{\"status\":null,\"priority\":1}", "{\"status\":\"WAITING\",\"priority\":1}"})
  void repeatedValueReturns200WithoutWrite(String body) {
    givenClient(port).contentType("application/json").body(body)
        .patch("/waitlists/wl/entries/e").then().statusCode(200)
        .body("updatedAt", equalTo(timestamp.toString()));
    verify(storage, never()).updateEntryIfUnchanged(any(), any());
  }

  @Test
  void terminalStateCannotBeLeftBySecondPatch() {
    when(storage.findEntry("wl", "e")).thenReturn(Optional.of(current),
        Optional.of(current.withStatus(EntryStatus.CANCELLED)));
    givenClient(port).contentType("application/json").body("{\"status\":\"CANCELLED\"}")
        .patch("/waitlists/wl/entries/e").then().statusCode(200)
        .body("status", equalTo("CANCELLED"));
    givenClient(port).contentType("application/json")
        .body("{\"status\":\"WAITING\",\"priority\":2}")
        .patch("/waitlists/wl/entries/e").then().statusCode(400)
        .body("error", equalTo("INVALID_STATE_TRANSITION"));
    verify(storage, times(1)).updateEntryIfUnchanged(any(), any());
  }

  private void patchPriority(int code) {
    givenClient(port).contentType("application/json").body("{\"priority\":5}")
        .patch("/waitlists/wl/entries/e").then().statusCode(code)
        .body("error", equalTo("NOT_FOUND"));
    verify(storage, never()).updateEntryIfUnchanged(any(), any());
  }
}

