package ru.lookbook.repository;

import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioAsyncClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import java.io.ByteArrayInputStream;
import java.time.Duration;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/** Адаптирует асинхронный SDK MinIO. Поток тела ответа читается вне сетевого цикла. */
public final class MinioObjectRepository implements ObjectRepository {
  private static final Duration BUCKET_TTL = Duration.ofHours(1);
  private final MinioAsyncClient client;
  private final Mono<Void> ready;

  public MinioObjectRepository(
      final String endpoint, final String user, final String password, final String bucket) {
    client = MinioAsyncClient.builder().endpoint(endpoint).credentials(user, password).build();
    ready =
        call(() -> client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build()))
            .flatMap(
                exists ->
                    Boolean.TRUE.equals(exists)
                        ? Mono.<Void>empty()
                        : call(() ->
                                client.makeBucket(MakeBucketArgs.builder().bucket(bucket).build()))
                            .then())
            .cache(ignored -> Duration.ZERO, error -> Duration.ZERO, () -> BUCKET_TTL);
  }

  private static <T> Mono<T> call(final Callable<CompletableFuture<T>> task) {
    return Mono.fromCallable(task)
        .subscribeOn(Schedulers.boundedElastic())
        .flatMap(Mono::fromFuture);
  }

  @Override
  public Mono<Void> put(
      final String bucket, final String key, final byte[] bytes, final String mediaType) {
    return ready.then(
        call(() ->
                client.putObject(
                    PutObjectArgs.builder()
                        .bucket(bucket)
                        .object(key)
                        .contentType(mediaType)
                        .stream(new ByteArrayInputStream(bytes), bytes.length, -1)
                        .build()))
            .then());
  }

  @Override
  public Mono<byte[]> read(final String bucket, final String key, final int limit) {
    return ready
        .then(
            call(
                () -> client.getObject(GetObjectArgs.builder().bucket(bucket).object(key).build())))
        .flatMap(
            stream ->
                Mono.using(
                    () -> stream,
                    data ->
                        Mono.fromCallable(() -> data.readNBytes(limit))
                            .subscribeOn(Schedulers.boundedElastic())));
  }

  @Override
  public Mono<Void> remove(final String bucket, final String key) {
    return ready.then(
        call(() ->
                client.removeObject(RemoveObjectArgs.builder().bucket(bucket).object(key).build()))
            .then());
  }
}
