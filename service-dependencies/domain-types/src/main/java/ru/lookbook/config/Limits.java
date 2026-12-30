package ru.lookbook.config;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** Ограничения входных данных, общие для валидации HTTP-запросов и бизнес-правил. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class Limits {
  public static final int PHOTO_BYTES = 12 * 1024 * 1024;
  public static final int PAGE_SIZE = 100;

  public static final int LOGIN_MIN = 3, LOGIN_MAX = 40;
  public static final int PASSWORD_MIN = 10, PASSWORD_MAX_BYTES = 72, PASSWORD_INPUT_MAX = 128;
  public static final int CATEGORY_KEY = 40, CATEGORY_COUNT = 64, KINDS_PER_CATEGORY = 64;
  public static final int LABEL = 36, FOLDER_VERSION = 60, EVENT_COUNT = 64;
  public static final int EVENT_KEY = 32, EVENT_TIP = 500, EVENT_USERS = 1000;
  public static final int OFFER_ID = 32, OFFER_NAME = 90, OFFER_URL = 600, OFFER_COUNT = 100;
  public static final int RECOMMENDATIONS = 6, LOOK_ITEMS = 6, VARIANT_MAX = 9999;
  public static final int ITEM_NAME = 80, BATCH_ITEMS = 24;
  public static final int CITY = 90, TEMP_MIN = -90, TEMP_MAX = 60;
  public static final int MIN_OFFSET_MINUTES = -720, MAX_OFFSET_MINUTES = 840;
  public static final String MIN_LAT = "-90", MAX_LAT = "90", MIN_LON = "-180", MAX_LON = "180";
}
