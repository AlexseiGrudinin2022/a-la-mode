package ru.lookbook.entity;

import lombok.With;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.InsertOnlyProperty;
import org.springframework.data.relational.core.mapping.Table;
import ru.lookbook.dto.Catalog.Role;

/** Смена роли не перезаписывает логин и хеш пароля. */
@Table("accounts")
public record Account(
    @Id long id,
    @InsertOnlyProperty String login,
    @InsertOnlyProperty @Column("password_hash") String hash,
    @With Role role) {

  /** Закрытая проекция для проверки сеанса и списка пользователей без хеша. */
  public record Profile(long id, String login, Role role) {}

  public Profile profile() {
    return new Profile(id, login, role);
  }

  @Override
  public String toString() {
    return "Account[id=" + id + ", role=" + role + "]";
  }
}
