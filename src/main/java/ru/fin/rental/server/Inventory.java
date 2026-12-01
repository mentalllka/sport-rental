package ru.fin.rental.server;

import jakarta.persistence.*;

@Entity
@Table(name = "inventory")
class Inventory {
  @Id Long id;
  String code;

  @Column(name = "model_id")
  Long modelId;

  String condition;
}
