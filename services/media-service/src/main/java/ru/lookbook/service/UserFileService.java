package ru.lookbook.service;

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

/** Изолирует блокирующий S3 и проверяет владельца, длину и контрольную сумму каждого объекта. */
@Service
@lombok.extern.slf4j.Slf4j
class UserFileService {
  private final FileRepository records;
  private final ObjectRepository objects;
  private final String bucket;

  UserFileService(
      FileRepository records,
      ObjectRepository objects,
      @org.springframework.beans.factory.annotation.Value("${storage.bucket}") String bucket) {
    this.records = records;
    this.objects = objects;
    this.bucket = bucket;
  }

  private static String hash(byte[] data) throws java.security.NoSuchAlgorithmException {
    return java.util.HexFormat.of()
        .formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(data));
  }

  Mono<StoredFile> write(long owner, String path, String suffix, String mime, byte[] bytes) {
    var key = "users/" + owner + "/" + path + "/" + UUID.randomUUID() + suffix;
    return Mono.fromCallable(() -> new StoredFile(owner, bucket, key, hash(bytes), bytes.length))
        .subscribeOn(Schedulers.boundedElastic())
        .flatMap(
            f ->
                records
                    .reserve(f)
                    .then(
                        Mono.fromCallable(
                                () -> {
                                  objects.put(bucket, key, bytes, mime);
                                  return f;
                                })
                            .subscribeOn(Schedulers.boundedElastic())));
  }

  Mono<byte[]> read(long owner, StoredFile f) {
    return Mono.fromCallable(
            () -> {
              if (owner != f.ownerId()
                  || !bucket.equals(f.bucket())
                  || !f.objectKey().startsWith("users/" + owner + "/")
                  || f.bytes() > 12 * 1024 * 1024) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
              }
              var data = objects.read(bucket, f.objectKey(), f.bytes() + 1);
              if (data.length != f.bytes() || !hash(data).equals(f.checksum())) {
                throw new java.io.IOException("Повреждён файл");
              }
              return data;
            })
        .subscribeOn(Schedulers.boundedElastic());
  }

  @org.springframework.scheduling.annotation.Scheduled(fixedDelay = 15000)
  Mono<Void> cleanup() {
    return Flux.defer(records::expired)
        .flatMap(
            f ->
                Mono.fromRunnable(() -> objects.remove(f.bucket(), f.objectKey()))
                    .subscribeOn(Schedulers.boundedElastic())
                    .then(records.forget(f))
                    .onErrorResume(
                        e -> {
                          log.warn("Очистка объекта отложена");
                          return Mono.empty();
                        }),
            3)
        .then();
  }
}
