package ru.platform;

import io.minio.MinioClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import ru.lookbook.repository.MinioObjectRepository;
import ru.lookbook.repository.ObjectRepository;

/** Автоконфигурация minio-starter. */
@AutoConfiguration
@ConditionalOnClass(MinioClient.class)
@ConditionalOnProperty(name = "platform.minio.enabled", matchIfMissing = true)
public class StorageConfiguration {
  @Bean
  @ConditionalOnMissingBean
  ObjectRepository objects(
      @Value("${storage.endpoint}") String endpoint,
      @Value("${storage.user}") String user,
      @Value("${storage.password}") String password,
      @Value("${storage.bucket}") String bucket)
      throws Exception {
    return new MinioObjectRepository(endpoint, user, password, bucket);
  }
}
