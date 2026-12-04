package com.cvnstack.controller;

import static com.cvnstack.ClientInstanceRequests.givenClient;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.cvnstack.error.ApiException;
import com.cvnstack.model.Waitlist;
import com.cvnstack.service.CacheStorage;
import com.cvnstack.service.WaitlistStorage;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Checks create-waitlist HTTP responses through the real service with mocked storage.
 *
 * <p>AI-assisted.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CreateWaitlistControllerTest {

  @LocalServerPort
  private int port;

  @MockitoBean
  private WaitlistStorage storage;

  @MockitoBean
  private CacheStorage cache;

  @AfterEach
  void doesNotUseCache() {
    verifyNoInteractions(cache);
  }

  @Test
  void validPostReturns200WithGeneratedIdAndSettings() {
    when(storage.saveWaitlist(any())).thenAnswer(invocation -> invocation.getArgument(0));

    String id = givenClient(port, "  new-creator  ").contentType("application/json")
        .body("""
            {"name":"Support","maxLength":10,"processingTimePerEntryMinutes":5}
            """)
        .when().post("/waitlists")
        .then().statusCode(200)
        .body("name", equalTo("Support"))
        .body("maxLength", equalTo(10))
        .body("processingTimePerEntryMinutes", equalTo(5))
        .body("clientInstance", equalTo("new-creator"))
        .body("$", not(hasKey("updatedAt")))
        .extract().path("id");

    assertEquals(id, UUID.fromString(id).toString());
    verify(storage).saveWaitlist(new Waitlist(id, "Support", 10, 5, "new-creator"));
    verifyNoMoreInteractions(storage);
  }

  @Test
  void responseUsesPersistedSettings() {
    when(storage.saveWaitlist(any()))
        .thenReturn(new Waitlist("stored-id", "Stored", 20, 7, "cli-1"));

    givenClient(port).contentType("application/json")
        .body("""
            {"name":"Support","maxLength":10,"processingTimePerEntryMinutes":5}
            """)
        .when().post("/waitlists")
        .then().statusCode(200)
        .body("id", equalTo("stored-id"))
        .body("name", equalTo("Stored"))
        .body("maxLength", equalTo(20))
        .body("processingTimePerEntryMinutes", equalTo(7))
        .body("clientInstance", equalTo("cli-1"));

    verify(storage).saveWaitlist(any());
    verifyNoMoreInteractions(storage);
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "{}",
      "{\"maxLength\":10,\"processingTimePerEntryMinutes\":5}",
      "{\"name\":\"\",\"maxLength\":10,\"processingTimePerEntryMinutes\":5}",
      "{\"name\":null,\"maxLength\":10,\"processingTimePerEntryMinutes\":5}",
      "{\"name\":\" \",\"maxLength\":10,\"processingTimePerEntryMinutes\":5}",
      "{\"name\":\"Support\",\"maxLength\":0,\"processingTimePerEntryMinutes\":5}",
      "{\"name\":\"Support\",\"maxLength\":-1,\"processingTimePerEntryMinutes\":5}",
      "{\"name\":\"Support\",\"maxLength\":10,\"processingTimePerEntryMinutes\":0}",
      "{\"name\":\"Support\",\"maxLength\":10,\"processingTimePerEntryMinutes\":-1}"
  })
  void invalidSettingsReturn400WithoutPersistence(String body) {
    givenClient(port).contentType("application/json").body(body)
        .when().post("/waitlists")
        .then().statusCode(400).body("error", equalTo("INVALID_REQUEST"));

    verifyNoInteractions(storage);
  }

  @ParameterizedTest
  @ValueSource(strings = {"null", "{", ""})
  void malformedOrMissingBodyReturns400WithoutPersistence(String body) {
    givenClient(port).contentType("application/json").body(body)
        .when().post("/waitlists")
        .then().statusCode(400);

    verifyNoInteractions(storage);
  }

  @ParameterizedTest
  @MethodSource("numericSettings")
  void numericSettingBinding(String field, String token, Integer value, String validationField) {
    String body = "{\"name\":\"Support\"";
    for (String setting : new String[] {"maxLength", "processingTimePerEntryMinutes"}) {
      String literal = setting.equals(field) ? token : "5";
      if (literal != null) {
        body += ",\"" + setting + "\":" + literal;
      }
    }
    if (value != null) {
      when(storage.saveWaitlist(any())).thenAnswer(call -> call.getArgument(0));
    }
    var response = givenClient(port).contentType("application/json").body(body + "}")
        .post("/waitlists").then();
    if (value != null) {
      response.statusCode(200).body(field, equalTo(value));
      verify(storage).saveWaitlist(any());
    } else {
      response.statusCode(400);
      if (validationField != null) {
        response.body("error", equalTo("INVALID_REQUEST"))
            .body("message", containsString(validationField));
      } else {
        response.body("path", equalTo("/waitlists"));
      }
      verifyNoInteractions(storage);
    }
  }

  private static Stream<Arguments> numericSettings() {
    return Stream.of("maxLength", "processingTimePerEntryMinutes").flatMap(field -> Stream.of(
        Arguments.of(field, "1", 1, null),
        Arguments.of(field, "2", 2, null),
        Arguments.of(field, "2147483647", Integer.MAX_VALUE, null),
        Arguments.of(field, "\"2\"", 2, null),
        Arguments.of(field, "2147483648", null, null),
        Arguments.of(field, "\"abc\"", null, null),
        Arguments.of(field, "2.5", null, null),
        Arguments.of(field, null, null, field),
        Arguments.of(field, "null", null, field)));
  }

  @Test
  void duplicateNameReturns409() {
    when(storage.saveWaitlist(any()))
        .thenThrow(ApiException.conflict("Waitlist name already exists"));

    givenClient(port).contentType("application/json")
        .body("""
            {"name":"Support","maxLength":10,"processingTimePerEntryMinutes":5}
            """)
        .when().post("/waitlists")
        .then().statusCode(409)
        .body("error", equalTo("CONFLICT"));

    verify(storage).saveWaitlist(any());
    verifyNoMoreInteractions(storage);
  }
}
