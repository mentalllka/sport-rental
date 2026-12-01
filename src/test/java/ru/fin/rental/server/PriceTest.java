package ru.fin.rental.server;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PriceTest {
  final Instant start = Instant.parse("2026-11-29T10:00:00Z");

  @ParameterizedTest
  @CsvSource({"0,150.50", "1,150.50", "3599,150.50", "3600,150.50", "3601,301.00", "7200,301.00"})
  void hourlyBoundaries(long seconds, String expected) {
    assertEquals(
        new BigDecimal(expected),
        LoanService.price(start, start.plusSeconds(seconds), new BigDecimal("150.50")));
  }

  @Test
  void fractionAfterHour() {
    assertEquals(
        new BigDecimal("20"),
        LoanService.price(start, start.plusSeconds(3600).plusNanos(1), BigDecimal.TEN));
  }

  @Test
  void negativeDuration() {
    assertThrows(
        Problem.class, () -> LoanService.price(start, start.minusSeconds(1), BigDecimal.ONE));
  }
}
