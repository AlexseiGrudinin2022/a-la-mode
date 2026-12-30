package ru.lookbook.dto;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;

/** Справочники гардероба с постоянными кодами для хранения и обмена. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class Catalog {

  /** Набор значков категорий. */
  public enum CategoryIcon {
    UPPER,
    LOWER,
    DRESS,
    OUTER,
    SHOES,
    BAG,
    ACCESSORY,
    FOLDER,
    STAR,
    HEART,
    SPORT,
    WATCH
  }

  /** Диапазон температуры для подбора одежды. */
  public enum Air {
    COLD,
    COOL,
    MILD,
    WARM,
    HOT
  }

  /** Время года в выбранном полушарии. */
  public enum Season {
    WINTER,
    SPRING,
    SUMMER,
    AUTUMN
  }

  /** Способ отображения исходной или стилизованной фотографии. */
  public enum Presentation {
    PHOTO,
    AUTO,
    ZIP,
    PULLOVER,
    CREW,
    TEE
  }

  /** Уровень доступа пользователя. */
  public enum Role {
    ADMIN,
    VISITOR
  }

  /** Функциональная группа для комплектования образов. */
  @RequiredArgsConstructor
  public enum Group {
    UPPER("Верх"),
    LOWER("Низ"),
    DRESS("Платья"),
    OUTER("Верхняя одежда"),
    SHOES("Обувь"),
    BAG("Сумки"),
    ACCESSORY("Аксессуары");
    public final String label;
  }

  /** Вид вещи с названием и группой. */
  @RequiredArgsConstructor
  public enum Kind {
    TEE("Футболка", Group.UPPER),
    TOP("Топ", Group.UPPER),
    SHIRT("Рубашка", Group.UPPER),
    KNIT("Свитер", Group.UPPER),
    HOODIE("Толстовка", Group.UPPER),
    JEANS("Джинсы", Group.LOWER),
    PANTS("Брюки", Group.LOWER),
    SKIRT("Юбка", Group.LOWER),
    SHORTS("Шорты", Group.LOWER),
    DRESS("Платье", Group.DRESS),
    JACKET("Куртка", Group.OUTER),
    COAT("Пальто", Group.OUTER),
    BLAZER("Жакет", Group.OUTER),
    SNEAKERS("Кроссовки", Group.SHOES),
    BOOTS("Ботинки", Group.SHOES),
    SHOES("Туфли", Group.SHOES),
    BAG("Сумка", Group.BAG),
    GLASSES("Очки", Group.ACCESSORY),
    HAT("Головной убор", Group.ACCESSORY),
    BELT("Ремень", Group.ACCESSORY),
    SCARF("Шарф", Group.ACCESSORY),
    JEWELRY("Украшение", Group.ACCESSORY);
    public final String label;
    public final Group group;
  }

  /** Цвет из палитры гардероба с кодом для интерфейса. */
  @RequiredArgsConstructor
  public enum Color {
    WHITE("Белый", "#fdfdfb"),
    BLACK("Чёрный", "#202023"),
    GREY("Серый", "#919295"),
    BEIGE("Бежевый", "#d7ba98"),
    BROWN("Коричневый", "#754734"),
    BLUE("Синий", "#416798"),
    SKY("Голубой", "#a0c9ed"),
    GREEN("Зелёный", "#477954"),
    KHAKI("Хаки", "#76784a"),
    RED("Красный", "#c72b3d"),
    PINK("Розовый", "#fa91bb"),
    PURPLE("Фиолетовый", "#8755a8"),
    YELLOW("Жёлтый", "#ffcd48"),
    ORANGE("Оранжевый", "#f68b39");
    public final String label;
    public final String hex;
  }

  /** Стиль одежды для сопоставления с мероприятием. */
  @RequiredArgsConstructor
  public enum Style {
    CASUAL("Повседневный"),
    CLASSIC("Классический"),
    SPORT("Спортивный"),
    ROMANTIC("Романтический"),
    BOLD("Дерзкий"),
    EVENING("Вечерний");
    public final String label;
  }

  /** Набор значков для конструктора мероприятий. */
  public enum EventIcon {
    CAFE,
    CONCERT,
    WALK,
    OFFICE,
    DATE,
    PARTY,
    STAR,
    CAMERA,
    PLANE,
    MUSIC,
    GIFT,
    SPORT,
    SUN,
    MOON,
    BOOK,
    SPARKLES
  }
}
