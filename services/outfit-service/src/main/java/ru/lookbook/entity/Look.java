package ru.lookbook.entity;

import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

/** Состав сохраняется в заданном пользователем порядке. */
@Table("looks")
@lombok.Value
public class Look {
  @Id Long id;
  @Column("owner_id") long owner;
  boolean demo;
  String occasion;
  ru.lookbook.dto.Catalog.Season season;
  Integer temperature;
  List<Long> items;
}
