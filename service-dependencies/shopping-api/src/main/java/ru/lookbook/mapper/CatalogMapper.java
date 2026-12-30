package ru.lookbook.mapper;

import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;
import ru.contract.shopping.model.CatalogItem;
import ru.lookbook.dto.Dto.Listing;

/** Переводит карточки между внутренним контрактом магазина и DTO подбора. */
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface CatalogMapper {
  List<CatalogItem> model(List<Listing> items);

  List<Listing> dto(List<CatalogItem> items);
}
