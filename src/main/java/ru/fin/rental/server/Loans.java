package ru.fin.rental.server;

import java.security.Principal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
class Loans {
  final LoanService service;
  final JdbcTemplate db;

  Loans(LoanService service, JdbcTemplate db) {
    this.service = service;
    this.db = db;
  }

  @PostMapping("/loans")
  Map<String, Long> issue(@RequestBody LoanService.Issue body, Principal user) {
    return Map.of("id", service.issue(body, user.getName()));
  }

  @PostMapping("/returns/{id}")
  Map<String, Object> receive(@PathVariable long id, @RequestBody LoanService.Receipt body) {
    return Map.of("cost", service.receive(id, body));
  }

  @GetMapping("/loans")
  List<Map<String, Object>> history() {
    return db.queryForList(
        """
select l.id,r.id as rental,c.name as customer,i.code,m.name as model,s.login,
r.issued_at,r.due_at,l.returned_at,l.rate,l.deposit,l.cost,
case when l.returned_at is not null then 'CLOSED' when r.due_at<now() then 'OVERDUE' else 'ACTIVE' end as status
from rental_line l join rental r on r.id=l.rental_id join customer c on c.id=r.customer_id
join inventory i on i.id=l.item_id join model m on m.id=i.model_id join staff s on s.id=r.staff_id
order by r.id desc,l.id
""");
  }

  @GetMapping("/stats")
  Map<String, Object> stats() {
    return db.queryForMap(
        """
        select (select count(*) from staff) as users,
        count(*) filter(where returned_at is null) as issued,
        count(*) filter(where returned_at is null and due_at<now()) as overdue,
        round(avg(extract(epoch from (returned_at-issued_at))/3600),2) as avg_hours,
        round(avg(extract(epoch from (returned_at-due_at))/3600)
          filter(where returned_at > due_at),2) as wait_hours,
        coalesce(sum(cost),0) as revenue from rental_line join rental on rental.id=rental_id
        """);
  }
}
