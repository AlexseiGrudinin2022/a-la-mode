package ru.lookbook.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Секрет первичного создания администратора. */
@ConfigurationProperties("app.admin")
@org.springframework.validation.annotation.Validated
public record AdminSettings(@jakarta.validation.constraints.NotBlank String password) {
  @Override
  public String toString() {
    return "AdminSettings[protected]";
  }
}
