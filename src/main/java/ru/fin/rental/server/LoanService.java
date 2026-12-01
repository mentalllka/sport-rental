package ru.fin.rental.server;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class LoanService {
  final JdbcTemplate db;
  final EntityManager entities;
  final Clock clock;

  LoanService(JdbcTemplate db, EntityManager entities, Clock clock) {
    this.db = db;
    this.entities = entities;
    this.clock = clock;
  }

  record Issue(long customerId, List<Long> items, Instant due) {}

  record Receipt(String condition) {}

  @Transactional
  public long issue(Issue request, String login) {
    Instant now = clock.instant();
    if (request.due() == null
        || !request.due().isAfter(now)
        || request.due().isAfter(now.plus(Duration.ofDays(365))))
      throw Problem.bad("Выберите срок возврата в будущем, в пределах года.");
    var ids = request.items();
    if (ids == null
        || ids.isEmpty()
        || ids.size() > 100
        || ids.contains(null)
        || new HashSet<>(ids).size() != ids.size())
      throw Problem.bad("Выберите от 1 до 100 разных экземпляров.");
    if (db.queryForList("select id from customer where id=?", request.customerId()).isEmpty())
      throw Problem.missing();
    long rental =
        db.queryForObject(
            """
            insert into rental(customer_id,staff_id,issued_at,due_at)
            select ?,id,?,? from staff where login=? returning id
            """,
            Long.class,
            request.customerId(),
            Timestamp.from(now),
            Timestamp.from(request.due()),
            login);
    for (long id : ids.stream().sorted().toList()) {
      Inventory item = entities.find(Inventory.class, id, LockModeType.PESSIMISTIC_WRITE);
      if (item == null) throw Problem.missing();
      if (!item.condition.equals("READY")) throw Problem.conflict("Экземпляр находится в ремонте.");
      if (db.queryForObject(
              "select count(*) from rental_line where item_id=? and returned_at is null",
              Long.class,
              id)
          > 0) throw Problem.conflict("Экземпляр уже выдан. Обновите каталог.");
      db.update(
          """
          insert into rental_line(rental_id,item_id,rate,deposit)
          select ?,?,t.rate,t.deposit from model m join tariff t on t.id=m.tariff_id where m.id=?
          """,
          rental,
          id,
          item.modelId);
    }
    return rental;
  }

  static BigDecimal price(Instant start, Instant end, BigDecimal rate) {
    Duration d = Duration.between(start, end);
    if (d.isNegative()) throw Problem.bad("Время возврата предшествует выдаче.");
    long hours = d.toHours();
    if (!d.minusHours(hours).isZero()) hours++;
    return rate.multiply(BigDecimal.valueOf(Math.max(1, hours)));
  }

  @Transactional
  public BigDecimal receive(long line, Receipt request) {
    if (!Set.of("READY", "REPAIR").contains(Objects.toString(request.condition(), "")))
      throw Problem.bad("Укажите состояние после возврата.");
    var rows =
        db.queryForList(
            """
            select l.item_id,l.rate,l.returned_at,r.issued_at from rental_line l
            join rental r on r.id=l.rental_id where l.id=? for update of l
            """,
            line);
    if (rows.isEmpty()) throw Problem.missing();
    var row = rows.getFirst();
    if (row.get("returned_at") != null) throw Problem.conflict("Этот экземпляр уже принят.");
    Instant now = clock.instant();
    BigDecimal cost =
        price(((Timestamp) row.get("issued_at")).toInstant(), now, (BigDecimal) row.get("rate"));
    db.update(
        "update rental_line set returned_at=?,cost=? where id=?", Timestamp.from(now), cost, line);
    db.update(
        "update inventory set condition=? where id=?", request.condition(), row.get("item_id"));
    return cost;
  }
}
