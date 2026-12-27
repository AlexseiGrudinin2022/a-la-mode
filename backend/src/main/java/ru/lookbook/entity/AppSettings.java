package ru.lookbook.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.Setter;

/** Хранит общие настройки и версию для оптимистической блокировки. */
@Getter
@Entity
@Table(name = "app_settings")
public class AppSettings {
  @Id private Integer id;
  @Version private long revision;

  @Setter
  @Column(columnDefinition = "text")
  private String payload;
}
