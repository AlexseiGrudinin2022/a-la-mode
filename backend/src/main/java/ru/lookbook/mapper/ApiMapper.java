package ru.lookbook.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.ReportingPolicy;
import ru.lookbook.dto.Dto;
import ru.lookbook.entity.Account;
import ru.lookbook.entity.Garment;
import ru.lookbook.model.Model;

/** Преобразует сущности, внутренние данные и внешние модели с проверкой полей при сборке. */
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface ApiMapper {
  /** Преобразует метаданные версии фото для истории в редакторе. */
  Model.Revision model(Dto.Revision value);

  /** Исключает хеш пароля и внутренние настройки из данных пользователя. */
  Dto.Account account(Account value);

  /** Собирает ответ API для структуры {@code Account}. */
  Model.Account model(Dto.Account value);

  /** Собирает ответ API для структуры {@code Session}. */
  Model.Session model(Dto.Session value);

  /** Передаёт проверенные поля запроса в сервис для структуры {@code Credentials}. */
  Dto.Credentials input(Model.Credentials value);

  /** Преобразует сущность вещи в карточку для сервисов. */
  Dto.Item item(Garment garment);

  /** Копирует изменяемые поля карточки, сохраняя владельца, режим и ссылку на фото. */
  @Mapping(target = "ownerId", ignore = true)
  @Mapping(target = "demo", ignore = true)
  @Mapping(target = "photoId", ignore = true)
  void update(Dto.Edit edit, @MappingTarget Garment garment);

  /** Собирает ответ API для структуры {@code Administration}. */
  Model.Administration model(Dto.Administration value);

  /** Передаёт проверенные поля запроса в сервис для структуры {@code Folders}. */
  Dto.Folders input(Model.Folders value);

  /** Собирает ответ API для структуры {@code Folders}. */
  Model.Folders model(Dto.Folders value);

  /** Собирает ответ API для структуры {@code Connection}. */
  Model.Connection model(Dto.Connection value);

  /** Передаёт проверенные поля запроса в сервис для структуры {@code Settings}. */
  Dto.Settings input(Model.Settings value);

  /** Собирает ответ API для структуры {@code Option}. */
  Model.Option model(Dto.Option value);

  /** Собирает ответ API для структуры {@code Config}. */
  Model.Config model(Dto.Config value);

  /** Собирает ответ API для структуры {@code Item}. */
  Model.Item model(Dto.Item value);

  /** Передаёт проверенные поля запроса в сервис для структуры {@code Edit}. */
  Dto.Edit input(Model.Edit value);

  /** Собирает ответ API для структуры {@code Preview}. */
  Model.Preview model(Dto.Preview value);

  /** Собирает ответ API для структуры {@code Product}. */
  Model.Product model(Dto.Product value);

  /** Собирает ответ API для структуры {@code Weather}. */
  Model.Weather model(Dto.Weather value);

  /** Передаёт проверенные поля запроса в сервис для структуры {@code City}. */
  Dto.City input(Model.City value);

  /** Собирает ответ API для структуры {@code Look}. */
  Model.Look model(Dto.Look value);

  /** Передаёт проверенные поля запроса в сервис для структуры {@code Plan}. */
  Dto.Plan input(Model.Plan value);

  /** Собирает ответ API для структуры {@code Purchase}. */
  Model.Purchase model(Dto.Purchase value);

  /** Передаёт проверенные поля запроса в сервис для структуры {@code Order}. */
  Dto.Order input(Model.Order value);

  /** Передаёт проверенные поля запроса в сервис для структуры {@code Save}. */
  Dto.Save input(Model.Save value);

  /** Собирает ответ API для структуры {@code Page}. */
  Model.Page model(Dto.Page value);
}
