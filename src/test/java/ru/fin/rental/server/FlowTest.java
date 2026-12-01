package ru.fin.rental.server;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"RENTAL_ADMIN_PASSWORD=example-test-password", "spring.main.banner-mode=off"})
class FlowTest {
  static EmbeddedPostgres pg;

  @DynamicPropertySource
  static void connect(DynamicPropertyRegistry properties) throws Exception {
    pg = EmbeddedPostgres.builder().setServerConfig("unix_socket_directories", "").start();
    properties.add("spring.datasource.url", () -> pg.getJdbcUrl("postgres", "postgres"));
    properties.add("spring.datasource.username", () -> "postgres");
    properties.add("spring.datasource.password", () -> "");
  }

  @AfterAll
  static void close() throws Exception {
    if (pg != null) pg.close();
  }

  @Autowired TestRestTemplate http;
  @Autowired JdbcTemplate db;
  TestRestTemplate admin;
  long customer, tariff, model, a, b, category;

  @BeforeEach
  void fixture() {
    db.execute(
        "truncate rental_line,rental,inventory,model,category,tariff,customer restart identity"
            + " cascade");
    db.update("delete from staff where login<>'admin'");
    admin = http.withBasicAuth("admin", "example-test-password");
    category = add("category", Map.of("name", "Зимний спорт"));
    tariff = add("tariff", Map.of("name", "Часовой", "rate", "150.50", "deposit", "1000"));
    model = add("model", Map.of("name", "Лыжи", "category_id", category, "tariff_id", tariff));
    a = stock("Л-01", "READY");
    b = stock("Л-02", "READY");
    customer = add("customer", Map.of("name", "Учебный клиент", "phone", "+70000000001"));
  }

  long stock(String code, String state) {
    return add("inventory", Map.of("code", code, "condition", state, "model_id", model));
  }

  long add(String kind, Object data) {
    var r = post(admin, "/data/" + kind, data);
    assertEquals(200, r.getStatusCode().value(), r.toString());
    return r.getBody().path("id").asLong();
  }

  ResponseEntity<JsonNode> post(TestRestTemplate who, String path, Object data) {
    return who.postForEntity("/api" + path, data, JsonNode.class);
  }

  ResponseEntity<JsonNode> change(TestRestTemplate who, String path, Object body) {
    return who.exchange("/api" + path, HttpMethod.PUT, new HttpEntity<>(body), JsonNode.class);
  }

  ResponseEntity<JsonNode> issue(Long... ids) {
    return post(
        admin,
        "/loans",
        Map.of(
            "customerId",
            customer,
            "items",
            List.of(ids),
            "due",
            Instant.now().plusSeconds(7200).toString()));
  }

  JsonNode history() {
    return admin.getForObject("/api/loans", JsonNode.class);
  }

  int status(ResponseEntity<?> response) {
    return response.getStatusCode().value();
  }

  @Test
  void partialReturnFreezesRateAndTracksRepair() {
    assertEquals(200, status(issue(a, b)));
    var lines = history();
    assertEquals(2, lines.size());
    assertEquals(
        200,
        status(
            change(
                admin,
                "/data/tariff/" + tariff,
                Map.of("name", "Новая ставка", "rate", "350", "deposit", "500"))));
    var result = post(admin, "/returns/" + lines.get(0).path("id"), Map.of("condition", "REPAIR"));
    assertEquals(150.5, result.getBody().path("cost").asDouble());
    assertEquals("CLOSED", history().get(0).path("status").asText());
    assertEquals("ACTIVE", history().get(1).path("status").asText());
    assertEquals(409, status(issue(a)));
    assertEquals(409, status(issue(b)));
    var s = admin.getForObject("/api/stats", JsonNode.class);
    assertEquals(1, s.path("issued").asInt());
    assertEquals(150.5, s.path("revenue").asDouble());
    assertEquals(
        200,
        status(post(admin, "/returns/" + lines.get(1).path("id"), Map.of("condition", "READY"))));
    assertEquals(200, status(issue(b)));
  }

  @Test
  void duplicateAndMissingItemsRollBack() {
    assertEquals(400, status(issue(a, a)));
    assertEquals(404, status(issue(a, 987654L)));
    assertEquals(0, db.queryForObject("select count(*) from rental", Integer.class));
    assertEquals(0, history().size());
    assertEquals(200, status(issue(a)));
  }

  @Test
  void invalidDueAndRepair() {
    assertEquals(
        400,
        status(
            post(
                admin,
                "/loans",
                Map.of(
                    "customerId",
                    customer,
                    "items",
                    List.of(a),
                    "due",
                    Instant.EPOCH.toString()))));
    assertEquals(409, status(issue(stock("Л-03", "REPAIR"))));
    assertEquals(0, history().size());
  }

  @Test
  void simultaneousIssue() throws Exception {
    try (var pool = Executors.newFixedThreadPool(2)) {
      var gate = new CyclicBarrier(2);
      Callable<Integer> tryIssue =
          () -> {
            gate.await();
            return status(issue(a));
          };
      var one = pool.submit(tryIssue);
      var two = pool.submit(tryIssue);
      assertEquals(
          List.of(200, 409),
          java.util.stream.Stream.of(one.get(20, TimeUnit.SECONDS), two.get(20, TimeUnit.SECONDS))
              .sorted()
              .toList());
    }
    assertEquals(1, history().size());
  }

  @Test
  void repeatReturnIsRejected() {
    issue(a);
    String path = "/returns/" + history().get(0).path("id");
    assertEquals(200, status(post(admin, path, Map.of("condition", "READY"))));
    assertEquals(409, status(post(admin, path, Map.of("condition", "READY"))));
  }

  @Test
  void guestAndRegistration() {
    assertEquals(401, status(http.getForEntity("/api/data/inventory", String.class)));
    var body = Map.of("login", "eva", "password", "test-long-pass");
    assertEquals(200, status(post(http, "/register", body)));
    assertEquals(409, status(post(http, "/register", body)));
    var user = http.withBasicAuth("eva", "test-long-pass");
    assertEquals(403, status(user.getForEntity("/api/data/customer", String.class)));
    var me = user.getForObject("/api/me", JsonNode.class);
    assertEquals("PENDING", me.path("role").asText());
    assertEquals(200, status(change(admin, "/users/" + me.path("id"), Map.of("role", "OPERATOR"))));
    assertEquals(200, status(user.getForEntity("/api/data/customer", String.class)));
    assertEquals(403, status(post(user, "/data/category", Map.of("name", "Запрещено"))));
    assertEquals(403, status(user.getForEntity("/api/users", String.class)));
    assertEquals(
        200,
        status(
            post(user, "/data/customer", Map.of("name", "Второй клиент", "phone", "80000000000"))));
  }

  @Test
  void invalidCredentialsAndRoles() {
    assertEquals(400, status(post(http, "/register", Map.of("login", "test", "password", "x"))));
    assertEquals(
        401, status(http.withBasicAuth("admin", "wrong").getForEntity("/api/me", String.class)));
    long id = admin.getForObject("/api/me", JsonNode.class).path("id").asLong();
    assertEquals(400, status(change(admin, "/users/" + id, Map.of("role", "PENDING"))));
  }

  @Test
  void directoryCrudAndReferences() {
    long id = add("category", Map.of("name", "Лето"));
    assertEquals(200, status(change(admin, "/data/category/" + id, Map.of("name", "Велоспорт"))));
    assertTrue(admin.getForObject("/api/data/category", String.class).contains("Велоспорт"));
    assertEquals(
        200,
        status(admin.exchange("/api/data/category/" + id, HttpMethod.DELETE, null, String.class)));
    assertEquals(
        409,
        status(
            admin.exchange(
                "/api/data/category/" + category, HttpMethod.DELETE, null, String.class)));
    assertEquals(404, status(change(admin, "/data/category/99999", Map.of("name", "Велоспорт"))));
  }

  @Test
  void invalidInputsAndDuplicateNumber() {
    assertEquals(
        400,
        status(
            post(admin, "/data/tariff", Map.of("name", "Ошибка", "rate", "-1", "deposit", "0"))));
    assertEquals(
        400, status(post(admin, "/data/customer", Map.of("name", "Клиент", "phone", "abcdefg"))));
    assertEquals(
        409,
        status(
            post(
                admin,
                "/data/inventory",
                Map.of("code", "Л-01", "model_id", model, "condition", "READY"))));
    assertEquals(
        400,
        status(
            post(
                admin,
                "/data/customer",
                Map.of("name", "Клиент", "phone", "70000000001", "unused", true))));
  }

  @org.springframework.boot.test.web.server.LocalServerPort int port;

  @Test
  void desktopLoginSearchAndScreens() throws Exception {
    issue(a, b);
    post(admin, "/returns/" + history().get(0).path("id"), Map.of("condition", "READY"));
    ru.fin.rental.client.ClientProbe.run("http://127.0.0.1:" + port + "/api");
  }

  @Test
  void overdueAndEmptyStats() {
    assertTrue(admin.getForObject("/api/stats", JsonNode.class).path("avg_hours").isNull());
    issue(a);
    db.update(
        "update rental set issued_at=now()-interval '2 hours',due_at=now()-interval '1 hour'");
    assertEquals("OVERDUE", history().get(0).path("status").asText());
    assertEquals(1, admin.getForObject("/api/stats", JsonNode.class).path("overdue").asInt());
    assertTrue(admin.getForObject("/api/stats", JsonNode.class).path("wait_hours").isNull());
    post(admin, "/returns/" + history().get(0).path("id"), Map.of("condition", "READY"));
    assertEquals(
        1.0, admin.getForObject("/api/stats", JsonNode.class).path("wait_hours").asDouble(), 0.01);
  }
}
