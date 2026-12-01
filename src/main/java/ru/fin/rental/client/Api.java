package ru.fin.rental.client;

import com.fasterxml.jackson.databind.*;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;

class Api {
  private final ObjectMapper json = new ObjectMapper();
  private final HttpClient http =
      HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
  private final String root;

  Api() {
    this(System.getenv().getOrDefault("RENTAL_API", "http://127.0.0.1:8080/api"));
  }

  Api(String root) {
    this.root = root;
  }

  private String auth;

  void login(String name, String password) {
    auth =
        Base64.getEncoder()
            .encodeToString((name + ":" + password).getBytes(StandardCharsets.UTF_8));
  }

  void logout() {
    auth = null;
  }

  JsonNode call(String method, String path, Object data) {
    try {
      var request = HttpRequest.newBuilder(URI.create(root + path)).timeout(Duration.ofSeconds(8));
      if (auth != null) request.header("Authorization", "Basic " + auth);
      var body =
          data == null
              ? HttpRequest.BodyPublishers.noBody()
              : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(data));
      var reply =
          http.send(
              request.header("Content-Type", "application/json").method(method, body).build(),
              HttpResponse.BodyHandlers.ofString());
      if (reply.statusCode() >= 400) {
        String fallback =
            switch (reply.statusCode()) {
              case 401 -> "Неверный логин или пароль.";
              case 403 -> "Для операции недостаточно прав.";
              case 404 -> "Запись или адрес не найдены.";
              default -> "Сервер не выполнил операцию. Обновите таблицу.";
            };
        String message = fallback;
        try {
          message = json.readTree(reply.body()).path("message").asText(fallback);
        } catch (Exception ignored) {
          /* Ответ прокси может не содержать JSON. */
        }
        throw new IllegalArgumentException(message);
      }
      return reply.body().isBlank() ? json.nullNode() : json.readTree(reply.body());
    } catch (java.io.IOException e) {
      throw new IllegalStateException(
          "Нет ответа сервера. Проверьте подключение и обновите таблицу.", e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Запрос прерван.", e);
    }
  }

  JsonNode get(String path) {
    return call("GET", path, null);
  }
}
