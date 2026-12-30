package ru.lookbook.entity;

import java.util.List;

/** Состав сохраняется в заданном пользователем порядке. */
@lombok.Value
public class Look {
  Long id;
  long owner;
  boolean demo;
  String occasion;
  ru.lookbook.dto.Catalog.Season season;
  Integer temperature;
  List<Long> items;
}
