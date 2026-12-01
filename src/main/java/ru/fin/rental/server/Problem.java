package ru.fin.rental.server;

import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

class Problem extends RuntimeException {
  final int status;

  Problem(int status, String message) {
    super(message);
    this.status = status;
  }

  static Problem bad(String message) {
    return new Problem(400, message);
  }

  static Problem missing() {
    return new Problem(404, "Запись не найдена. Обновите таблицу.");
  }

  static Problem conflict(String message) {
    return new Problem(409, message);
  }
}

@RestControllerAdvice
class ErrorAdvice {
  @ExceptionHandler(Problem.class)
  ResponseEntity<?> domain(Problem e) {
    return reply(e.status, e.getMessage());
  }

  @ExceptionHandler(DataIntegrityViolationException.class)
  ResponseEntity<?> constraint() {
    return reply(409, "Значение уже используется или запись связана с другими данными.");
  }

  @ExceptionHandler({
    HttpMessageNotReadableException.class,
    MethodArgumentTypeMismatchException.class
  })
  ResponseEntity<?> invalid() {
    return reply(400, "Проверьте формат полей запроса.");
  }

  @ExceptionHandler(org.springframework.dao.DataAccessException.class)
  ResponseEntity<?> database() {
    return reply(503, "Операция недоступна. Обновите данные и повторите попытку.");
  }

  private ResponseEntity<?> reply(int code, String message) {
    return ResponseEntity.status(code).body(Map.of("message", message));
  }
}
