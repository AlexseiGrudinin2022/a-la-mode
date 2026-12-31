package ru.lookbook.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.relational.core.mapping.Table;

/** Общие настройки. Нулевая версия уже существует после применения миграции. */
@Table("settings")
public record AppSettings(@Id int id, @Version Long revision, String payload) {
  public static final int SINGLETON = 1;
}
