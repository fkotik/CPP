package ru.cpp.backend.dto;

import ru.cpp.backend.entity.AppUser;

/** Строка таблицы пользователей. Хеш пароля сюда не попадает никогда. */
public record UserAdminDto(
        Integer id,
        String surname,
        String name,
        String patronymic,
        String fullName,
        String login,
        Integer roleId,
        String roleCode,
        String roleName,
        boolean active
) {
    public static UserAdminDto from(AppUser u) {
        return new UserAdminDto(
                u.getId(),
                u.getSurname(),
                u.getName(),
                u.getPatronymic(),
                u.getFullName(),
                u.getLogin(),
                u.getRole().getId(),
                u.getRole().getCode(),
                u.getRole().getName(),
                u.isActive());
    }
}