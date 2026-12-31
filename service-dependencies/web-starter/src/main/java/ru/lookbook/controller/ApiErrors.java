package ru.lookbook.controller;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.buffer.DataBufferLimitException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

/**
 * Преобразует исключения в единый формат ошибок HTTP без раскрытия внутреннего устройства сервера.
 */
@Slf4j
@RestControllerAdvice
public class ApiErrors {
  /** Сохраняет статус ожидаемых ошибок и записывает подробности непредвиденных сбоев в журнал. */
  @ExceptionHandler(Exception.class)
  public ProblemDetail handle(final Exception error) {
    return switch (error) {
      case ru.lookbook.dto.ImageFailure ex ->
          ProblemDetail.forStatusAndDetail(
              ex.isMalformed() ? HttpStatus.BAD_REQUEST : HttpStatus.UNPROCESSABLE_ENTITY,
              ex.getMessage());
      case ResponseStatusException ex -> ex.getBody();
      case DataBufferLimitException ex ->
          ProblemDetail.forStatusAndDetail(
              HttpStatus.CONTENT_TOO_LARGE, "Фото превышает допустимый размер.");
      case java.util.concurrent.RejectedExecutionException ex ->
          ProblemDetail.forStatusAndDetail(
              HttpStatus.SERVICE_UNAVAILABLE, "Очередь заполнена. Повторите позже.");
      case HttpMessageNotReadableException ex ->
          ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Проверьте значения полей.");
      case ErrorResponse ex ->
          ProblemDetail.forStatusAndDetail(ex.getStatusCode(), "Проверьте параметры запроса.");
      default -> {
        log.error("Не удалось обработать запрос", error);
        yield ProblemDetail.forStatusAndDetail(
            HttpStatus.INTERNAL_SERVER_ERROR, "Не удалось обработать запрос. Повторите попытку.");
      }
    };
  }
}
