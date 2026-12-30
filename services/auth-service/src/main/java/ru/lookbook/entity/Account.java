package ru.lookbook.entity;

import ru.lookbook.dto.Catalog.Role;

/** Хеш никогда не передаётся по REST. */
public record Account(long id, String login, String hash, Role role) {}
