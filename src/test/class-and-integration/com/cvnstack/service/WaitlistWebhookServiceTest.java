package com.cvnstack.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.cvnstack.error.ApiException;
import com.cvnstack.error.ErrorCode;
import com.cvnstack.model.Waitlist;
import com.cvnstack.model.response.WebhookResponse;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** Checks webhook registration validation and storage behavior. AI-assisted. */
class WaitlistWebhookServiceTest {

  private final WaitlistStorage storage = mock(WaitlistStorage.class);
  private final WaitlistWebhookService service = new WaitlistWebhookService(storage);

  @ParameterizedTest
  @ValueSource(strings = {"http://example.test:8080/hook", "https://example.test/hook?q=1"})
  void registersHttpAndHttpsUrls(String url) {
    Waitlist saved = new Waitlist("wl", "Support", 10, 5, "creator", 0, 0, url);
    when(storage.updateWebhookUrl("wl", url)).thenReturn(Optional.of(saved));

    assertEquals(new WebhookResponse("wl", url), service.register("wl", url));
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" ", "http://bad host", "ftp://example.test", "https:/hook",
      "http://user@example.test", "https://example.test/#fragment",
      "http://example.test:0", "http://example.test:65536"})
  void rejectsInvalidUrlsBeforeAccessingStorage(String url) {
    ApiException error = assertThrows(ApiException.class, () -> service.register("wl", url));

    assertEquals(ErrorCode.INVALID_REQUEST, error.errorCode());
    verifyNoInteractions(storage);
  }

  @Test
  void returnsNotFoundWhenWaitlistDoesNotExist() {
    String url = "https://example.test/hook";
    when(storage.updateWebhookUrl("missing", url)).thenReturn(Optional.empty());

    ApiException error = assertThrows(ApiException.class, () -> service.register("missing", url));

    assertEquals(ErrorCode.NOT_FOUND, error.errorCode());
  }
}
