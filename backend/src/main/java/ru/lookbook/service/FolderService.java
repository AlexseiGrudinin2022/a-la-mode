package ru.lookbook.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ru.lookbook.dto.Dto.Category;
import ru.lookbook.dto.Dto.Folders;
import ru.lookbook.dto.Dto.Settings;
import ru.lookbook.entity.Account;
import ru.lookbook.repository.AccountRepository;
import ru.lookbook.repository.GarmentRepository;

/** Управляет выбором личных категорий и наследованием общих настроек. */
@RequiredArgsConstructor
@Service
@Transactional
public class FolderService {
  private final AccountRepository accounts;
  private final GarmentRepository garments;
  private final SettingsService settings;
  private final ObjectMapper json;

  /** Восстанавливает список категорий из данных пользователя. */
  private Folders read(Account account, Settings rules) {
    boolean inherited = account.getCategoryJson() == null;
    String version =
        account.getCategoryRevision()
            + "-"
            + (inherited ? rules.revision().toString() : "personal");
    try {
      return new Folders(
          version,
          inherited,
          inherited
              ? rules.categories()
              : List.of(json.readValue(account.getCategoryJson(), Category[].class)));
    } catch (JsonProcessingException ex) {
      throw new IllegalStateException(ex);
    }
  }

  /** Возвращает действующие категории и версию для согласования изменений. */
  @Transactional(readOnly = true)
  public Folders current(Settings rules) {
    return read(accounts.findById(CurrentUser.id()).orElseThrow(), rules);
  }

  /** Проверяет возможность назначить выбранную категорию заданной вещи. */
  public void checkAssignment(String id) {
    if (id == null) {
      return;
    }
    var rules = settings.lockDefaults();
    var own = read(accounts.lockCategories(CurrentUser.id()), rules);
    if (own.categories().stream().noneMatch(c -> c.id().equals(id))) {
      throw new ResponseStatusException(
          HttpStatus.CONFLICT, "Категория удалена. Обновите гардероб.");
    }
  }

  /** Проверяет версию, сохраняет выбор и сбрасывает недействительные привязки. */
  public Folders change(Folders edit) {
    var rules = settings.lockDefaults();
    var account = accounts.lockCategories(CurrentUser.id());
    var old = read(account, rules);
    if (!edit.version().equals(old.version())) {
      throw new ResponseStatusException(
          HttpStatus.CONFLICT, "Категории изменились. Обновите страницу.");
    }
    var next =
        edit.inherited()
            ? rules.categories()
            : SettingsValidationService.categories(edit.categories(), old.categories());
    var removed =
        old.categories().stream()
            .map(Category::id)
            .filter(id -> next.stream().noneMatch(c -> id.equals(c.id())))
            .toList();
    if (!removed.isEmpty()) {
      garments.resetPersonal(account.getId(), removed);
    }
    try {
      account.replaceCategories(edit.inherited() ? null : json.writeValueAsString(next));
    } catch (JsonProcessingException ex) {
      throw new IllegalStateException(ex);
    }
    return read(account, rules);
  }
}
