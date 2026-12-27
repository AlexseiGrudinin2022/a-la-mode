package ru.lookbook.service;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ru.lookbook.dto.Dto;
import ru.lookbook.mapper.ApiMapper;
import ru.lookbook.repository.AccountRepository;

/** Отвечает за вход, регистрацию и начальную настройку администратора. */
@Service
@Order(-2)
@Transactional
public class AccountService implements ApplicationRunner {
  static final long ADMIN_ID = 1L;
  public static final String SESSION_KEY = "wardrobe.account";
  private final CredentialsService credentials;
  private final UserManagementService users;
  private final AccountRepository accounts;
  private final ApiMapper mapper;
  private final String initial;
  private final SettingsService settings;

  public AccountService(
      AccountRepository accounts,
      CredentialsService credentials,
      UserManagementService users,
      SettingsService settings,
      ApiMapper mapper,
      @Value("${app.admin.password}") String initial) {
    this.accounts = accounts;
    this.settings = settings;
    this.credentials = credentials;
    this.users = users;
    this.mapper = mapper;
    this.initial = initial;
  }

  /** Задаёт пароль исходной записи только при первичной инициализации. */
  @Override
  public void run(ApplicationArguments args) {
    var admin = accounts.findById(ADMIN_ID).orElseThrow();
    if (admin.getPasswordHash() == null) {
      admin.setPasswordHash(credentials.hash(initial));
    }
  }

  /** Находит пользователя с актуальными правами для восстановления сессии. */
  @Transactional(readOnly = true)
  public Optional<Dto.Account> find(long id) {
    return accounts.findById(id).map(mapper::account);
  }

  /** Возвращает пользователя, токен и доступность регистрации. */
  @Transactional(readOnly = true)
  public Dto.Session session(String csrf) {
    return new Dto.Session(CurrentUser.account(), csrf, settings.current().registration());
  }

  /** Проверяет учётные данные и начинает новую сессию. */
  public Dto.Account login(Dto.Credentials input, HttpServletRequest request) {
    var acc = accounts.findByLogin(credentials.normalize(input.login())).orElse(null);
    String hash = acc == null ? null : acc.getPasswordHash();
    if (!credentials.matches(input.password(), hash)) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Неверный логин или пароль.");
    }
    return signIn(mapper.account(acc), request);
  }

  /** Меняет сессию при входе и сохраняет идентификатор пользователя. */
  private Dto.Account signIn(Dto.Account acc, HttpServletRequest request) {
    var session = request.getSession(true);
    request.changeSessionId();
    session.setAttribute(SESSION_KEY, acc.id());
    return acc;
  }

  /** Проверяет доступность регистрации, создаёт посетителя и выполняет вход. */
  public Dto.Account register(Dto.Credentials input, HttpServletRequest request) {
    if (!settings.current().registration()) {
      throw new ResponseStatusException(
          HttpStatus.CONFLICT, "Регистрация закрыта. Обратитесь к администратору.");
    }
    return signIn(users.createVisitor(input), request);
  }
}
