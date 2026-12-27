package ru.lookbook.entity;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;
import ru.lookbook.dto.Catalog.Occasion;
import ru.lookbook.dto.Catalog.Season;

/** Хранит состав образа, мероприятие и условия при сохранении. */
@Getter
@Setter
@Entity
@Table(name = "looks")
public class Look {
  @Setter(AccessLevel.NONE)
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  private long ownerId;

  @Enumerated(EnumType.STRING)
  private Occasion occasion;

  private boolean demo;

  @Enumerated(EnumType.STRING)
  private Season season;

  private Integer temperature;

  @ElementCollection
  @CollectionTable(name = "look_items", joinColumns = @JoinColumn(name = "look_id"))
  @OrderColumn(name = "position")
  @Column(name = "item_id")
  private List<Long> items;
}
