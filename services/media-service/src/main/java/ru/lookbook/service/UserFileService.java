package ru.lookbook.service;

import java.time.Duration;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import ru.lookbook.entity.StoredFile;
import ru.lookbook.repository.FileRepository;
import ru.lookbook.repository.ObjectRepository;

/** Проверяет владельца, длину и контрольную сумму каждого объекта. */
@Service
@lombok.extern.slf4j.Slf4j
class UserFileService {
  private static final int CLEANUP_CONCURRENCY = 3;
  private static final int CLEANUP_BATCH_SIZE = 32;
  private static final Duration CLEANUP_LEASE = Duration.ofMinutes(1);
  private final FileRepository records;
  private final ObjectRepository objects;
  private final String bucket;

  UserFileService(
      final FileRepository records,
      final ObjectRepository objects,
      @org.springframework.beans.factory.annotation.Value("${storage.bucket}")
          final String bucket) {
    this.records = records;
    this.objects = objects;
    this.bucket = bucket;
  }

  private static String hash(final byte[] data) throws java.security.NoSuchAlgorithmException {
    return java.util.HexFormat.of()
        .formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(data));
  }

  Mono<StoredFile> write(
      final long owner,
      final String path,
      final String suffix,
      final String mime,
      final byte[] bytes) {
    final var key = "users/" + owner + "/" + path + "/" + UUID.randomUUID() + suffix;
    return Mono.fromCallable(() -> hash(bytes))
        .subscribeOn(Schedulers.boundedElastic())
        .flatMap(checksum -> records.reserve(owner, bucket, key, checksum, bytes.length))
        .flatMap(file -> objects.put(bucket, key, bytes, mime).thenReturn(file));
  }

  Mono<Void> retain(final long owner, final StoredFile file) {
    if (owner != file.ownerId() || file.deadline() == null) {
      return Mono.error(new IllegalStateException("Нет действующего резервирования файла"));
    }
    return records.retain(owner, file.objectKey(), file.deadline())
        .filter(count -> count == 1)
        .switchIfEmpty(Mono.error(new IllegalStateException("Отсутствует активная запись о файле")))
        .then();
  }

  Mono<byte[]> read(final long owner, final StoredFile f) {
    if (owner != f.ownerId()
        || !bucket.equals(f.bucket())
        || !f.objectKey().startsWith("users/" + owner + "/")
        || f.bytes() > ru.lookbook.config.Limits.PHOTO_BYTES) {
      return Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
    return objects
        .read(bucket, f.objectKey(), f.bytes() + 1)
        .publishOn(Schedulers.boundedElastic())
        .flatMap(
            data ->
                Mono.fromCallable(
                    () -> {
                      if (data.length != f.bytes() || !hash(data).equals(f.checksum())) {
                        throw new java.io.IOException("Повреждён файл");
                      }
                      return data;
                    }));
  }

  @org.springframework.scheduling.annotation.Scheduled(
      fixedDelayString = "${media.cleanup-delay:15s}")
  Mono<Void> cleanup() {
    return Flux.defer(() -> records.expired(CLEANUP_BATCH_SIZE, CLEANUP_LEASE.toMillis()))
        .flatMap(
            f ->
                objects
                    .remove(f.bucket(), f.objectKey())
                    .then(records.deleteByOwnerIdAndObjectKeyAndDeadline(
                        f.ownerId(), f.objectKey(), f.deadline()))
                    .onErrorResume(
                        e -> {
                          log.warn("Очистка объекта отложена");
                          return Mono.empty();
                        }),
            CLEANUP_CONCURRENCY)
        .then();
  }
}
