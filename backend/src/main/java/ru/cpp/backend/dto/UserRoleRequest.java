package ru.cpp.backend.dto;

import jakarta.validation.constraints.NotNull;

public record UserRoleRequest(
        @NotNull(message = "Выберите роль")
        Integer roleId
) {
}