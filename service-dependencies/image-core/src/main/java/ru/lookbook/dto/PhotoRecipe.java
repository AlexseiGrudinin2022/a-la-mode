package ru.lookbook.dto;

import java.util.List;
import java.util.Objects;
import ru.lookbook.config.Limits;
import ru.lookbook.dto.Catalog.Color;
import ru.lookbook.dto.Catalog.Kind;

/** Версионированный сценарий разбора одного кадра без исходных пикселей и исполняемого кода. */
public record PhotoRecipe(int version, String fingerprint, Mode mode, List<Step> steps) {
  /** Версия сценария включает правила разбиения. Старые маски разрезали пару ботинок. */
  public static final int VERSION = 2;

  public static final String MODEL_SET = "alamode-onnx-1";
  public static final int REGION_SIDE = 512, MATTE_SIDE = 320;

  /** Разделяет сценарии разных операций редактора. */
  public enum Mode {
    SPLIT,
    SINGLE,
    RETOUCH
  }

  /** Каждая команда строит ровно один результат из текущего снимка. */
  public enum Action {
    WORN,
    ISOLATE,
    CUT,
    RETOUCH
  }

  /** Битовая область предмета и, при наличии, полупрозрачная маска краёв. */
  public record Step(Action action, Kind kind, Color color, byte[] region, byte[] matte) {
    public Step {
      Objects.requireNonNull(kind);
      Objects.requireNonNull(color);
      if (region != null && (region.length == 0 || region.length > REGION_SIDE * REGION_SIDE / 8)
          || matte != null && matte.length != MATTE_SIDE * MATTE_SIDE) {
        throw new IllegalArgumentException("Недопустимый размер маски");
      }
      final boolean valid =
          switch (action) {
            case WORN -> region != null && matte == null;
            case ISOLATE -> region != null;
            case CUT -> region == null && matte != null;
            case RETOUCH -> region == null && matte == null;
          };
      if (!valid) {
        throw new IllegalArgumentException("Маски не соответствуют операции");
      }
    }
  }

  public PhotoRecipe {
    steps = List.copyOf(steps);
    if (version != VERSION
        || steps.isEmpty()
        || steps.size() > Limits.BATCH_ITEMS
        || mode != Mode.SPLIT && steps.size() != 1) {
      throw new IllegalArgumentException("Неверная версия или число команд");
    }
    for (final Step step : steps) {
      final boolean compatible =
          switch (mode) {
            case RETOUCH -> step.action == Action.RETOUCH;
            case SINGLE -> step.action == Action.CUT;
            case SPLIT -> step.action != Action.RETOUCH;
          };
      if (!compatible) {
        throw new IllegalArgumentException("Неподходящий режим обработки");
      }
    }
  }
}
