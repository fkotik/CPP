package ru.cpp.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Форма "Создание пользователя". Пароль вводит администратор. */
public record UserCreateRequest(

        @NotBlank(message = "Укажите фамилию")
        @Size(max = 50, message = "Не длиннее 50 символов")
        String surname,

        @NotBlank(message = "Укажите имя")
        @Size(max = 50, message = "Не длиннее 50 символов")
        String name,

        @Size(max = 50, message = "Не длиннее 50 символов")
        String patronymic,   // необязательное

        @NotBlank(message = "Укажите логин")
        @Pattern(regexp = "^[a-z0-9._-]{3,50}$",
                message = "3–50 символов: строчные латинские буквы, цифры, точка, дефис, подчёркивание")
        String login,

        @NotNull(message = "Выберите роль")
        Integer roleId,

        @NotBlank(message = "Укажите пароль")
        @Size(min = 8, max = 72, message = "От 8 до 72 символов")
        String password
) {
    // У record toString() по умолчанию печатает ВСЕ поля, включая пароль. Если кто-то
    // случайно залогирует запрос, пароль окажется в логе. Поэтому переопределяем.
    @Override
    public String toString() {
        return "UserCreateRequest[login=" + login + ", roleId=" + roleId + ", password=***]";
    }
}