package ru.lookbook.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;
import ru.contract.shopping.model.CatalogPage;
import ru.lookbook.dto.Dto.CatalogResult;

/** Переводит карточки между внутренним контрактом магазина и DTO подбора. */
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface CatalogMapper {
  CatalogPage model(CatalogResult value);

  CatalogResult dto(CatalogPage value);
}
