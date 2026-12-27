package ru.lookbook.repository;

import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import java.io.ByteArrayInputStream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

/** Реализует операции над объектами в закрытом бакете MinIO. */
@Repository
@ConditionalOnProperty(name = "storage.endpoint")
public class MinioObjectRepository implements ObjectRepository {
  private final MinioClient client;

  public MinioObjectRepository(
      @Value("${storage.endpoint}") String endpoint,
      @Value("${storage.user}") String user,
      @Value("${storage.password}") String password,
      @Value("${storage.bucket}") String bucket)
      throws Exception {

    client = MinioClient.builder().endpoint(endpoint).credentials(user, password).build();
    if (!client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build())) {
      client.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
    }
  }

  /** Загружает объект с указанием его формата. */
  @Override
  public void put(String bucket, String key, byte[] bytes, String mediaType) {
    try {
      client.putObject(
          PutObjectArgs.builder()
              .bucket(bucket)
              .object(key)
              .contentType(mediaType)
              .stream(new ByteArrayInputStream(bytes), bytes.length, -1)
              .build());
    } catch (Exception e) {
      throw new IllegalStateException("MinIO write failed", e);
    }
  }

  /** Получает исходные байты объекта по ключу. */
  @Override
  public byte[] read(String bucket, String key, int limit) {
    try (var data = client.getObject(GetObjectArgs.builder().bucket(bucket).object(key).build())) {
      return data.readNBytes(limit);
    } catch (Exception e) {
      throw new IllegalStateException("MinIO read failed", e);
    }
  }

  /** Удаляет объект по ключу. */
  @Override
  public void remove(String bucket, String key) {
    try {
      client.removeObject(RemoveObjectArgs.builder().bucket(bucket).object(key).build());
    } catch (Exception e) {
      throw new IllegalStateException("MinIO cleanup failed", e);
    }
  }
}
