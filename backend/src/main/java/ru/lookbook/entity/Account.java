package ru.lookbook.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import ru.lookbook.dto.Catalog.Role;

/** Хранит учётную запись, хеш пароля и версию личных категорий. */
@Getter
@Entity
@Table(name = "accounts")
public class Account {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(columnDefinition = "text")
  private String categoryJson;

  private long categoryRevision;

  /** Заменяет личные настройки и увеличивает номер редакции для защиты от потери изменений. */
  public void replaceCategories(String json) {
    categoryJson = json;
    categoryRevision++;
  }

  @Setter private String login;
  @Setter private String passwordHash;

  @Setter
  @Enumerated(EnumType.STRING)
  private Role role;
}
