package ru.lookbook.build;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipFile;
import javax.imageio.ImageIO;

/** Собирает локальный ресурс WorldClim для личного использования при первой сборке. */
public final class ClimateGrid {
  private static final String NAME = "wc2.1_10m_tavg";
  private static final String SOURCE =
      "https://geodata.ucdavis.edu/climate/worldclim/2_1/base/" + NAME + ".zip";
  private static final String SHA256 =
      "5e567dcfe94379b94229492849ce91078b1c6e5210aaf435fba449fae6b95405";
  private static final Path OUTPUT = Path.of("src/main/resources/climate/monthly.bin.gz");
  private static final int WIDTH = 2160, HEIGHT = 1080;

  private ClimateGrid() {}

  /** Принимает путь к исходному ZIP или получает архив у поставщика. */
  public static void main(String[] args) throws IOException, NoSuchAlgorithmException {
    if (Files.isRegularFile(OUTPUT)) {
      return;
    }
    Files.createDirectories(OUTPUT.getParent());
    Path archive = args.length == 0 ? download() : Path.of(args[0]);
    var digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(archive));
    if (!SHA256.equals(HexFormat.of().formatHex(digest))) {
      throw new IOException("Unexpected WorldClim SHA-256: " + archive);
    }
    Path grid = Files.createTempFile(OUTPUT.getParent(), "monthly-", ".tmp");
    try {
      try (var source = new ZipFile(archive.toFile());
          var out = new GZIPOutputStream(Files.newOutputStream(grid))) {
        for (int month = 1; month <= 12; month++) {
          out.write(monthlyData(source, month));
        }
      }
      Files.move(grid, OUTPUT);
    } finally {
      Files.deleteIfExists(grid);
    }
  }

  private static Path download() throws IOException {
    System.out.println("WorldClim 2.1: " + SOURCE);
    var connection = URI.create(SOURCE).toURL().openConnection();
    connection.setConnectTimeout(60_000);
    connection.setReadTimeout(180_000);
    Path archive = Files.createTempFile(NAME, ".zip");
    archive.toFile().deleteOnExit();
    try (var in = connection.getInputStream();
        var target = Files.newOutputStream(archive)) {
      in.transferTo(target);
    }
    return archive;
  }

  /** Целые градусы с округлением к ближайшему чётному при равенстве, над водой −128. */
  private static byte[] monthlyData(ZipFile source, int month) throws IOException {
    String name = String.format(Locale.ROOT, "%s_%02d.tif", NAME, month);
    try (var in = source.getInputStream(source.getEntry(name))) {
      var raster = ImageIO.read(in).getRaster();
      if (raster.getWidth() != WIDTH || raster.getHeight() != HEIGHT) {
        throw new IOException("Unexpected WorldClim grid: " + name);
      }
      byte[] grid = new byte[WIDTH * HEIGHT];
      for (int i = 0; i < grid.length; i++) {
        float value = raster.getSampleFloat(i % WIDTH, i / WIDTH, 0);
        grid[i] = value >= -100 && value <= 60 ? (byte) Math.rint(value) : Byte.MIN_VALUE;
      }
      return grid;
    }
  }
}
