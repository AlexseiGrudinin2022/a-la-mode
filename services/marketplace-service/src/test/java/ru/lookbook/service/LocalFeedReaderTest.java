package ru.lookbook.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import reactor.test.StepVerifier;

/** Проверяет повторное чтение, ограничение размера и запрет перехода по ссылке. */
class LocalFeedReaderTest {
  @Test
  void readsFreshBytesOnlyWhenSubscribed(@TempDir final Path directory) throws IOException {
    final var file = directory.resolve("offers.yml");
    final var catalog = LocalFeedReader.read(file, 8);
    StepVerifier.create(catalog).expectError(IOException.class).verify();
    Files.writeString(file, "шарф");
    StepVerifier.create(catalog).expectNext("шарф").verifyComplete();
    Files.writeString(file, "свитер");
    StepVerifier.create(catalog).expectError(IOException.class).verify();
    Files.writeString(file, "");
    StepVerifier.create(catalog).expectError(IOException.class).verify();
  }

  @Test
  @EnabledOnOs(OS.LINUX)
  void refusesSymbolicLinks(@TempDir final Path directory) throws IOException {
    final var target = Files.writeString(directory.resolve("other"), "data");
    final var link = Files.createSymbolicLink(directory.resolve("offers.yml"), target);
    StepVerifier.create(LocalFeedReader.read(link, 8)).expectError(IOException.class).verify();
  }
}
