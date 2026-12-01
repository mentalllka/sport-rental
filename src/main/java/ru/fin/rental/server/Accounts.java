package ru.fin.rental.server;

import java.security.Principal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
class Accounts {
  final JdbcTemplate db;
  final BCryptPasswordEncoder encoder;

  Accounts(JdbcTemplate db, BCryptPasswordEncoder encoder) {
    this.db = db;
    this.encoder = encoder;
  }

  record Signup(String login, String password) {}

  record Role(String role) {}

  @PostMapping("/register")
  void register(@RequestBody Signup s) {
    if (s.login() == null || !s.login().matches("[A-Za-z0-9_.-]{3,40}"))
      throw Problem.bad(
          "Логин: от 3 до 40 латинских букв, цифр, точек, дефисов или подчёркиваний.");
    Access.checkPassword(s.password());
    db.update(
        "insert into staff(login,password_hash,role) values(?,?,'PENDING')",
        s.login().toLowerCase(Locale.ROOT),
        encoder.encode(s.password()));
  }

  @GetMapping("/me")
  Map<String, Object> me(Principal p) {
    return db.queryForMap("select id,login,role from staff where login=?", p.getName());
  }

  @GetMapping("/users")
  List<Map<String, Object>> users() {
    return db.queryForList("select id,login,role from staff order by id");
  }

  @PutMapping("/users/{id}")
  @Transactional
  void role(@PathVariable long id, @RequestBody Role value, Principal p) {
    if (!Set.of("OPERATOR", "ADMIN", "PENDING").contains(Objects.toString(value.role(), "")))
      throw Problem.bad("Выберите роль из списка.");
    db.execute("lock table staff in share row exclusive mode");
    if (db.queryForObject(
            "select count(*) from staff where login=? and role='ADMIN'", Long.class, p.getName())
        == 0) throw new Problem(403, "Ваши полномочия изменились. Войдите заново.");
    if (db.queryForObject(
            "select count(*) from staff where id=? and login=?", Long.class, id, p.getName())
        > 0) throw Problem.bad("Изменять собственную роль нельзя.");
    if (db.update("update staff set role=? where id=?", value.role(), id) == 0)
      throw Problem.missing();
  }
}
