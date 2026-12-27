package ru.lookbook.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;

/** Хранит выбранный товар и отметку о покупке в гардеробе владельца. */
@Getter
@Setter
@Entity
@Table(name = "purchases")
public class Purchase {
  @Setter(AccessLevel.NONE)
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  private long ownerId;

  private String product;
  private boolean demo;
  private boolean bought;
}
