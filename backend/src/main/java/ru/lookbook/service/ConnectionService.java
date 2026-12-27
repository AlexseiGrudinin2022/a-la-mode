package ru.lookbook.service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ru.lookbook.dto.Dto;

/** Проверяет внешнее соединение с разными интервалами после успеха и ошибки. */
@Service
@RequiredArgsConstructor
public class ConnectionService {
  private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2),
      REQUEST_TIMEOUT = Duration.ofSeconds(3);
  private static final long ONLINE_TTL = Duration.ofMinutes(1).toMillis(),
      OFFLINE_TTL = Duration.ofSeconds(12).toMillis();

  private final YandexApiService api;
  private final HttpClient client = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
  private long next;
  private boolean connected;

  /** Возвращает последнее состояние, обновляя его при истечении срока проверки. */
  public synchronized Dto.Connection status() {
    if (System.currentTimeMillis() >= next) {
      try {
        var request =
            HttpRequest.newBuilder(
                    api.configured()
                        ? YandexApiService.ENDPOINT
                        : URI.create(YandexPageService.URL))
                .method("HEAD", HttpRequest.BodyPublishers.noBody())
                .timeout(REQUEST_TIMEOUT)
                .build();
        client.send(request, HttpResponse.BodyHandlers.discarding());
        connected = true;
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        connected = false;
      } catch (IOException e) {
        connected = false;
      }
      next = System.currentTimeMillis() + (connected ? ONLINE_TTL : OFFLINE_TTL);
    }
    return new Dto.Connection(connected);
  }
}
