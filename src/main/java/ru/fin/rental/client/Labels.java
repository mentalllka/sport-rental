package ru.fin.rental.client;

import static java.util.Map.entry;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Map;

class Labels {
  static final Map<String, String> names =
      Map.ofEntries(
          entry("id", "№"),
          entry("name", "Название / ФИО"),
          entry("code", "Инв. номер"),
          entry("model", "Модель"),
          entry("category", "Категория"),
          entry("tariff", "Тариф"),
          entry("rate", "₽/час"),
          entry("deposit", "Залог, ₽"),
          entry("condition", "Состояние"),
          entry("status", "Статус"),
          entry("phone", "Телефон"),
          entry("customer", "Клиент"),
          entry("rental", "№ выдачи"),
          entry("login", "Сотрудник"),
          entry("role", "Роль"),
          entry("cost", "Стоимость, ₽"),
          entry("issued_at", "Выдано"),
          entry("due_at", "Срок возврата"),
          entry("returned_at", "Возвращено"),
          entry("users", "Всего пользователей"),
          entry("issued", "На руках, шт."),
          entry("overdue", "Просрочено, шт."),
          entry("wait_hours", "Среднее ожидание после истечения срока, ч"),
          entry("avg_hours", "Среднее пользование, ч"),
          entry("revenue", "Начислено, ₽"),
          entry("category_id", "Категория"),
          entry("tariff_id", "Тариф"),
          entry("model_id", "Модель"));
  static final Map<String, String> states =
      Map.ofEntries(
          entry("READY", "Доступен"),
          entry("REPAIR", "В ремонте"),
          entry("ISSUED", "Выдан"),
          entry("CLOSED", "Закрыта"),
          entry("ACTIVE", "Открыта"),
          entry("OVERDUE", "Просрочена"),
          entry("ADMIN", "Администратор"),
          entry("OPERATOR", "Оператор"),
          entry("PENDING", "Ожидает допуска"));

  static String display(String field, String value) {
    if (value == null || value.isEmpty()) return "—";
    if (field.endsWith("_at")) {
      try {
        return DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
            .withZone(ZoneId.systemDefault())
            .format(Instant.parse(value));
      } catch (java.time.DateTimeException ignored) {
      }
    }
    if (java.util.Set.of("condition", "status", "role").contains(field))
      return states.getOrDefault(value, value);
    return value;
  }
}
