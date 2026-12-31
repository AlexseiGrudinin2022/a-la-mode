package ru.platform;

import io.minio.MinioAsyncClient;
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
@ConditionalOnClass(MinioAsyncClient.class)
@ConditionalOnProperty(name = "platform.minio.enabled", matchIfMissing = true)
public class StorageConfiguration {
  @Bean
  @ConditionalOnMissingBean
  ObjectRepository objects(
      @Value("${storage.endpoint}") final String endpoint,
      @Value("${storage.user}") final String user,
      @Value("${storage.password}") final String password,
      @Value("${storage.bucket}") final String bucket) {
    return new MinioObjectRepository(endpoint, user, password, bucket);
  }
}
