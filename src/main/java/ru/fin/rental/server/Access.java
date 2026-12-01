package ru.fin.rental.server;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
class Access {
  @Bean
  BCryptPasswordEncoder encoder() {
    return new BCryptPasswordEncoder();
  }

  @Bean
  UserDetailsService userDetails(JdbcTemplate db) {
    return name ->
        db
            .query(
                "select login,password_hash,role from staff where login=?",
                (r, n) ->
                    User.withUsername(r.getString(1))
                        .password(r.getString(2))
                        .roles(r.getString(3))
                        .build(),
                name.toLowerCase(Locale.ROOT))
            .stream()
            .findFirst()
            .orElseThrow(() -> new UsernameNotFoundException("Логин"));
  }

  @Bean
  ApplicationRunner bootstrap(
      JdbcTemplate db,
      BCryptPasswordEncoder encoder,
      @Value("${RENTAL_ADMIN_PASSWORD:}") String password) {
    return args -> {
      if (db.queryForObject("select count(*) from staff where role='ADMIN'", Long.class) == 0) {
        checkPassword(password);
        db.update(
            "insert into staff(login,password_hash,role) values('admin',?,'ADMIN') on conflict do"
                + " nothing",
            encoder.encode(password));
      }
    };
  }

  static void checkPassword(String password) {
    if (password == null
        || password.length() < 8
        || password.getBytes(StandardCharsets.UTF_8).length > 72)
      throw Problem.bad("Пароль должен содержать не менее 8 символов и занимать не более 72 байт.");
  }

  @Bean
  SecurityFilterChain security(HttpSecurity http) throws Exception {
    http.csrf(c -> c.disable())
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            a ->
                a.requestMatchers(HttpMethod.POST, "/api/register")
                    .permitAll()
                    .requestMatchers("/api/me")
                    .authenticated()
                    .requestMatchers("/api/users/**")
                    .hasRole("ADMIN")
                    .requestMatchers("/api/**")
                    .hasAnyRole("ADMIN", "OPERATOR")
                    .anyRequest()
                    .denyAll())
        .httpBasic(b -> b.authenticationEntryPoint((req, res, e) -> res.sendError(401)))
        .exceptionHandling(
            e ->
                e.authenticationEntryPoint((req, res, x) -> res.setStatus(401))
                    .accessDeniedHandler((req, res, x) -> res.setStatus(403)));
    return http.build();
  }
}
