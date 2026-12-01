package ru.fin.rental.server;

import java.math.BigDecimal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/data/{kind}")
class Directory {
  enum Kind {
    category("name", "select id,name from category"),
    tariff("name,rate,deposit", "select id,name,rate,deposit from tariff"),
    model(
        "name,category_id,tariff_id",
        "select m.id,m.name,c.name as category,t.name as tariff,m.category_id,m.tariff_id from"
            + " model m join category c on c.id=m.category_id join tariff t on t.id=m.tariff_id"),
    inventory(
        "code,model_id,condition",
        """
select i.id,i.code,m.name as model,c.name as category,t.rate,t.deposit,i.condition,
  case when l.id is not null then 'ISSUED' else i.condition end as status,i.model_id
from inventory i join model m on m.id=i.model_id join category c on c.id=m.category_id
join tariff t on t.id=m.tariff_id left join rental_line l on l.item_id=i.id and l.returned_at is null
"""),
    customer("name,phone", "select id,name,phone from customer");
    final List<String> fields;
    final String query;

    Kind(String fields, String query) {
      this.fields = List.of(fields.split(","));
      this.query = query;
    }
  }

  final JdbcTemplate db;

  Directory(JdbcTemplate db) {
    this.db = db;
  }

  @GetMapping
  List<Map<String, Object>> list(@PathVariable Kind kind) {
    return db.queryForList(kind.query + " order by 1");
  }

  void permit(Kind kind, Authentication auth) {
    if (kind != Kind.customer
        && auth.getAuthorities().stream().noneMatch(a -> a.getAuthority().equals("ROLE_ADMIN")))
      throw new Problem(403, "Изменение справочника доступно администратору.");
  }

  Object validate(String field, String value) {
    String text = Objects.toString(value, "").trim();
    if (text.isEmpty() || text.length() > 120)
      throw Problem.bad("Заполните поля. Максимум 120 символов.");
    try {
      if (field.endsWith("_id")) {
        long id = Long.parseLong(text);
        if (id < 1) throw Problem.bad("Выберите существующую запись.");
        return id;
      }
      if (field.equals("rate") || field.equals("deposit")) {
        BigDecimal number = new BigDecimal(text.replace(',', '.'));
        if (number.scale() > 2
            || number.signum() < 0
            || number.compareTo(new BigDecimal("99999999.99")) > 0
            || (field.equals("rate") && number.signum() == 0))
          throw Problem.bad("Проверьте сумму и число копеек.");
        return number;
      }
    } catch (NumberFormatException e) {
      throw Problem.bad("В поле ожидается число.");
    }
    if (field.equals("phone")
        && (!text.matches("[+0-9() -]{7,30}")
            || !text.replaceAll("\\D", "").matches("[0-9]{7,15}")))
      throw Problem.bad("Телефон должен содержать от 7 до 15 цифр.");
    if (field.equals("condition") && !Set.of("READY", "REPAIR").contains(text))
      throw Problem.bad("Выберите состояние экземпляра.");
    return text;
  }

  List<Object> values(Kind kind, Map<String, String> data) {
    if (!data.keySet().equals(new HashSet<>(kind.fields)))
      throw Problem.bad("Неверный состав полей.");
    return new ArrayList<>(kind.fields.stream().map(f -> validate(f, data.get(f))).toList());
  }

  @PostMapping
  Map<String, Long> add(
      @PathVariable Kind kind, @RequestBody Map<String, String> data, Authentication auth) {
    permit(kind, auth);
    String sql =
        "insert into "
            + kind.name()
            + "("
            + String.join(",", kind.fields)
            + ") values ("
            + String.join(",", Collections.nCopies(kind.fields.size(), "?"))
            + ") returning id";
    return Map.of("id", db.queryForObject(sql, Long.class, values(kind, data).toArray()));
  }

  @PutMapping("/{id}")
  @Transactional
  void edit(
      @PathVariable Kind kind,
      @PathVariable long id,
      @RequestBody Map<String, String> data,
      Authentication auth) {
    permit(kind, auth);
    if (kind == Kind.inventory) {
      if (db.queryForList("select id from inventory where id=? for update", id).isEmpty())
        throw Problem.missing();
      if (db.queryForObject(
              "select count(*) from rental_line where item_id=? and returned_at is null",
              Long.class,
              id)
          > 0) throw Problem.conflict("Сначала оформите возврат этого экземпляра.");
    }
    var args = values(kind, data);
    args.add(id);
    String set = String.join(",", kind.fields.stream().map(f -> f + "=?").toList());
    if (db.update("update " + kind.name() + " set " + set + " where id=?", args.toArray()) == 0)
      throw Problem.missing();
  }

  @DeleteMapping("/{id}")
  void remove(@PathVariable Kind kind, @PathVariable long id, Authentication auth) {
    permit(kind, auth);
    if (db.update("delete from " + kind.name() + " where id=?", id) == 0) throw Problem.missing();
  }
}
