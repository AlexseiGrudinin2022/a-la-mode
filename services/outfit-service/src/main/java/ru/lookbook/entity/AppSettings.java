package ru.lookbook.entity;

/** Снимок общих правил с монотонной ревизией. */
public record AppSettings(long revision, String payload) {}
