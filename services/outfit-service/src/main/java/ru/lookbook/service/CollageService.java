package ru.lookbook.service;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import ru.lookbook.config.Limits;
import ru.lookbook.dto.Catalog.Group;
import ru.lookbook.dto.Dto;
import ru.platform.Peer;

/** Собирает изображение комплекта из актуальных фотографий владельца без записи копии. */
@RequiredArgsConstructor
@Service
public class CollageService {
  private static final Box SINGLE = new Box(60, 70, 880, 1260);
  private static final Box PAIR_MAIN = new Box(36, 65, 800, 860);
  private static final Box PAIR_DETAIL = new Box(304, 873, 642, 454);
  private static final Box DRESS_RIGHT = new Box(435, 60, 534, 1220);
  private static final Box TOP_RIGHT = new Box(443, 48, 530, 465);
  private static final Box TOP_CENTER = new Box(158, 45, 684, 535);
  private static final Box TOP_ONLY = new Box(425, 100, 545, 660);
  private static final Box BOTTOM_RIGHT = new Box(475, 470, 472, 881);
  private static final Box BOTTOM_CENTER = new Box(183, 546, 634, 815);
  private static final Box BOTTOM_ONLY = new Box(469, 110, 490, 1200);
  private static final Box OUTER_LEFT = new Box(24, 28, 542, 627);
  private static final Box SHOES_RIGHT = new Box(410, 970, 535, 350);

  /** Горизонтальное положение и базовый размер дополнительного предмета. */
  private record Column(int x, int width, int height) {}

  private static final Map<Group, Column> EXTRAS =
      Map.of(
          Group.SHOES,
          new Column(43, 534, 295),
          Group.BAG,
          new Column(32, 423, 335),
          Group.ACCESSORY,
          new Column(108, 295, 190));
  private static final int BELOW_OUTER = 652,
      EXTRAS_TOP = 142,
      BELOW_TOP = 430,
      EXTRA_WIDTH = 80,
      GAP = 10;
  private static final double MAX_SCALE = 1.48, BASELINE = 1350;
  private static final int WIDTH = 1000, HEIGHT = 1400;
  private final Peer peer;
  private final WardrobeClient wardrobe;

  private record Box(int x, int y, int width, int height) {}

  /** Проверяет состав образа и рисует вещи в порядке наложения. */
  public Mono<Dto.Image> render(final long owner, final List<Long> ids) {
    if (ids.isEmpty() || ids.size() > Limits.LOOK_ITEMS) {
      throw invalid();
    }
    return wardrobe
        .selected(owner, ids)
        .flatMap(
            items -> {
              if (items.size() != ids.size()
                  || items.stream().map(Dto.Item::demo).distinct().count() != 1) {
                throw invalid();
              }
              return peer.post("media-service", "/internal/v1/images", owner, items, byte[][].class)
                  .flatMap(
                      images ->
                          Mono.fromCallable(() -> draw(items, images))
                              .subscribeOn(Schedulers.boundedElastic()));
            });
  }

  private Dto.Image draw(final List<Dto.Item> items, final byte[][] images) throws IOException {
    final var byGroup = new EnumMap<Group, Dto.Item>(Group.class);
    for (final var item : items) {
      if (byGroup.put(item.kind().group, item) != null) {
        throw invalid();
      }
    }
    final var slots = layout(byGroup.keySet());
    final var result = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
    final Graphics2D g = result.createGraphics();
    try {
      g.setColor(java.awt.Color.WHITE);
      g.fillRect(0, 0, WIDTH, HEIGHT);
      g.setRenderingHint(
          RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
      for (final var group :
          List.of(
              Group.OUTER,
              Group.LOWER,
              Group.DRESS,
              Group.UPPER,
              Group.BAG,
              Group.ACCESSORY,
              Group.SHOES)) {
        if (!byGroup.containsKey(group)) {
          continue;
        }
        final var item = byGroup.get(group);
        final var data = images[items.indexOf(item)];
        final var image = trim(ImageIO.read(new ByteArrayInputStream(data)));
        final Box box = slots.get(group);
        final double scale =
            Math.min(
                (double) box.width / image.getWidth(), (double) box.height / image.getHeight());
        final int w = (int) Math.round(scale * image.getWidth()),
            h = (int) Math.round(scale * image.getHeight());
        final int x = box.x + (box.width - w) / 2, y = box.y + (box.height - h) / 2;
        g.drawImage(image, x, y, w, h, null);
      }
    } finally {
      g.dispose();
    }
    final var output = new ByteArrayOutputStream();
    ImageIO.write(result, "png", output);
    return new Dto.Image(output.toByteArray(), "image/png");
  }

  /** Размещает основные вещи и аксессуары с учётом свободного места. */
  private Map<Group, Box> layout(final Set<Group> groups) {
    final Map<Group, Box> slots = new EnumMap<>(Group.class);
    if (groups.size() == 1) {
      slots.put(groups.iterator().next(), SINGLE);
    } else if (groups.size() == 2
        && !(groups.contains(Group.LOWER) && groups.contains(Group.UPPER))) {
      final var order =
          List.of(
                  Group.DRESS,
                  Group.OUTER,
                  Group.UPPER,
                  Group.LOWER,
                  Group.BAG,
                  Group.ACCESSORY,
                  Group.SHOES)
              .stream()
              .filter(groups::contains)
              .toList();
      slots.put(order.getFirst(), PAIR_MAIN);
      slots.put(order.getLast(), PAIR_DETAIL);
    } else {
      // Основные вещи размещаем справа, аксессуары под верхней одеждой слева.
      final boolean dress = groups.contains(Group.DRESS),
          outer = groups.contains(Group.OUTER),
          top = groups.contains(Group.UPPER);
      final boolean lower = groups.contains(Group.LOWER);
      final boolean left =
          outer
              || groups.contains(Group.ACCESSORY)
              || groups.contains(Group.BAG)
              || groups.contains(Group.SHOES);
      if (dress) {
        slots.put(Group.DRESS, DRESS_RIGHT);
      }
      if (top) {
        slots.put(Group.UPPER, lower ? (left ? TOP_RIGHT : TOP_CENTER) : TOP_ONLY);
      }
      if (lower) {
        slots.put(Group.LOWER, top ? (left ? BOTTOM_RIGHT : BOTTOM_CENTER) : BOTTOM_ONLY);
      }
      if (outer) {
        slots.put(Group.OUTER, OUTER_LEFT);
      }
      final List<Group> extras =
          List.of(Group.BAG, Group.ACCESSORY, Group.SHOES).stream()
              .filter(groups::contains)
              .toList();
      int y = outer ? BELOW_OUTER : EXTRAS_TOP;
      final int base = outer ? 0 : EXTRA_WIDTH;
      final int total = extras.stream().mapToInt(g -> EXTRAS.get(g).height()).sum();
      final double unit = Math.min(MAX_SCALE, (BASELINE - y) / Math.max(1, total));
      if (!outer && !lower && !dress) {
        y = BELOW_TOP;
      }
      for (final var group : extras) {
        final int height = (int) Math.round(unit * EXTRAS.get(group).height());
        final int width = EXTRAS.get(group).width();
        final int x = EXTRAS.get(group).x();
        if (!lower && !dress && group == Group.SHOES) {
          slots.put(group, SHOES_RIGHT);
        } else {
          slots.put(group, new Box(x, y, width + base / 2, height - GAP));
        }
        y += height;
      }
    }
    return slots;
  }

  /** Убирает только связанный с краем фон, сохраняя светлые участки ткани. */
  private static BufferedImage trim(final BufferedImage input) {
    final int w = input.getWidth(), h = input.getHeight();
    final var rgb = input.getRGB(0, 0, w, h, null, 0, w);
    final int[] queue = new int[rgb.length];
    int end = 0;
    for (int p = 0; p < rgb.length; p++) {
      final boolean border = p < w || p >= rgb.length - w || p % w == 0 || p % w == w - 1;
      if (border && isPaper(rgb[p])) {
        queue[end++] = p;
        rgb[p] = 0;
      }
    }
    final int[] offsets = {1, -1, w, -w};
    for (int i = 0; i < end; i++) {
      final int p = queue[i];
      for (final int offset : offsets) {
        final int q = p + offset;
        if (q < 0 || q >= rgb.length || !isPaper(rgb[q])) {
          continue;
        }
        queue[end++] = q;
        rgb[q] = 0;
      }
    }
    int l = w, t = h, r = 0, b = 0;
    for (int p = 0; p < rgb.length; p++) {
      if (rgb[p] != 0) {
        l = Math.min(l, p % w);
        r = Math.max(r, p % w);
        t = Math.min(t, p / w);
        b = Math.max(b, p / w);
      }
    }
    if (l >= r || t >= b) {
      return input;
    }
    final var cut = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
    cut.setRGB(0, 0, w, h, rgb, 0, w);
    return cut.getSubimage(l, t, r - l + 1, b - t + 1);
  }

  /** Проверяет принадлежность пикселя к нейтральному фону. */
  private static boolean isPaper(final int rgb) {
    return (rgb & 255) > 246 && ((rgb >> 8) & 255) > 246 && ((rgb >> 16) & 255) > 246;
  }

  /** Создаёт ошибку для недопустимого состава коллажа. */
  private ResponseStatusException invalid() {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Проверьте состав образа.");
  }
}
