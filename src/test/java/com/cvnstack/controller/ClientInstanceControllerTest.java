package com.cvnstack.controller;

import static com.cvnstack.ClientInstanceRequests.givenClient;
import static org.hamcrest.Matchers.equalTo;
import static org.mockito.Mockito.verifyNoInteractions;

import com.cvnstack.service.CacheStorage;
import com.cvnstack.service.WaitlistStorage;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Checks required client headers and routing for incomplete waitlist URLs.
 *
 * <p>AI-assisted.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ClientInstanceControllerTest {

  @LocalServerPort
  private int port;

  @MockitoBean
  private WaitlistStorage storage;

  @MockitoBean
  private CacheStorage cache;

  @ParameterizedTest
  @MethodSource("writeRequestsWithInvalidHeaders")
  void writeRejectsMissingOrBlankHeader(String method, String path, String body, String header) {
    var request = givenClient(port, header);
    if (body != null) {
      request.contentType("application/json").body(body);
    }
    request.when().request(method, path).then().statusCode(400)
        .body("error", equalTo("INVALID_REQUEST"))
        .body("message", equalTo("X-Client-Instance must not be blank"));
    verifyNoInteractions(storage, cache);
  }

  private static Stream<Arguments> writeRequestsWithInvalidHeaders() {
    return Stream.of(null, "", " ", "\t").flatMap(header -> Stream.of(
        Arguments.of("POST", "/waitlists",
            "{\"name\":\"Support\",\"maxLength\":10,\"processingTimePerEntryMinutes\":5}", header),
        Arguments.of("POST", "/waitlists/wl/entries", "{\"name\":\"Alice\"}", header),
        Arguments.of("POST", "/waitlists/wl/serve-next", null, header),
        Arguments.of("POST", "/waitlists/wl/webhooks",
            "{\"url\":\"https://example.test/callback\"}", header),
        Arguments.of("PATCH", "/waitlists/wl/entries/e", "{\"priority\":5}", header),
        Arguments.of("DELETE", "/waitlists/wl/entries/e", null, header)));
  }

  @ParameterizedTest
  @MethodSource("missingPathSegments")
  void missingPathSegmentUsesFrameworkRouting(String method, String path, String body, int status) {
    var request = givenClient(port);
    if (body != null) {
      request.contentType("application/json").body(body);
    }
    request.when().request(method, path).then().statusCode(status)
        .body("path", equalTo(path));
    verifyNoInteractions(storage, cache);
  }

  private static Stream<Arguments> missingPathSegments() {
    return Stream.of(
        Arguments.of("GET", "/waitlists", null, 405),
        Arguments.of("POST", "/waitlists/entries", "{\"name\":\"Alice\"}", 405),
        Arguments.of("GET", "/waitlists/entries/e", null, 404),
        Arguments.of("GET", "/waitlists/wl/entries", null, 405),
        Arguments.of("POST", "/waitlists/serve-next", null, 405),
        Arguments.of("PATCH", "/waitlists/entries/e", "{\"priority\":5}", 404),
        Arguments.of("PATCH", "/waitlists/wl/entries", "{\"priority\":5}", 405),
        Arguments.of("DELETE", "/waitlists/entries/e", null, 404),
        Arguments.of("DELETE", "/waitlists/wl/entries", null, 405));
  }
}
