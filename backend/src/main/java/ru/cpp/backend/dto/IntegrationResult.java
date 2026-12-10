package ru.cpp.backend.dto;

import java.util.List;

/**
 * Итог обработки пачки.
 * received   = сколько записей пришло
 * saved      = сколько реально сохранено или обновлено
 * duplicates = сколько проигнорировано как повтор
 * rejected   = записи с ошибкой (index считается с 0) и причиной
 * Всегда выполняется: received = saved + duplicates + rejected.size()
 */
public record IntegrationResult(int received, int saved, int duplicates, List<Rejection> rejected) {

    public record Rejection(int index, String reason) {}
}