package ru.lookbook.entity;

import java.time.Instant;

/** Снимок публичной выдачи без персональных данных. */
public record MarketCache(String payload, Instant checkedAt) {}
