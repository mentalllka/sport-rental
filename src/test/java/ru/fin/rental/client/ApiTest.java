package ru.fin.rental.client;

import static org.junit.jupiter.api.Assertions.*;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ApiTest {
  @ParameterizedTest
  @CsvSource({"401,Неверный логин или пароль.", "403,Для операции недостаточно прав.",
      "404,Запись или адрес не найдены.", "409,Экземпляр занят."})
  void showsServerErrorOrLocalExplanation(int status, String expected) throws Exception {
    HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/catalog", exchange -> {
      String body = status == 409 ? "{\"message\":\"Экземпляр занят.\"}" : "";
      byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
      exchange.sendResponseHeaders(status, bytes.length);
      try (var stream = exchange.getResponseBody()) { stream.write(bytes); }
    });
    server.start();
    try {
      Api api = new Api("http://127.0.0.1:" + server.getAddress().getPort());
      var error = assertThrows(IllegalArgumentException.class, () -> api.get("/catalog"));
      assertEquals(expected, error.getMessage());
    } finally {
      server.stop(0);
    }
  }
}
