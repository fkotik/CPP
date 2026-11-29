package ru.cpp.backend.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import ru.cpp.backend.dto.RoleOptionDto;
import ru.cpp.backend.dto.UserAdminDto;
import ru.cpp.backend.dto.UserCreateRequest;
import ru.cpp.backend.dto.UserRoleRequest;
import ru.cpp.backend.service.UserAdminService;

import java.util.List;

@RestController
@RequestMapping("/api/users")
@PreAuthorize("hasRole('ADMIN')")   // на уровне класса: действует на ВСЕ методы ниже
public class UserAdminController {

    private final UserAdminService service;

    public UserAdminController(UserAdminService service) {
        this.service = service;
    }

    @GetMapping
    public List<UserAdminDto> list() {
        return service.list();
    }

    // Список ролей для выпадающего списка в форме
    @GetMapping("/roles")
    public List<RoleOptionDto> roles() {
        return service.roles();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UserAdminDto create(@Valid @RequestBody UserCreateRequest request) {
        return service.create(request);
    }

    // PATCH = частичное изменение ресурса (здесь меняется только роль)
    @PatchMapping("/{id}/role")
    public UserAdminDto changeRole(@PathVariable Integer id,
                                   @Valid @RequestBody UserRoleRequest request,
                                   Authentication auth) {
        return service.changeRole(id, request.roleId(), auth.getName());
    }

    @PostMapping("/{id}/deactivate")
    public UserAdminDto deactivate(@PathVariable Integer id, Authentication auth) {
        return service.setActive(id, false, auth.getName());
    }

    @PostMapping("/{id}/activate")
    public UserAdminDto activate(@PathVariable Integer id, Authentication auth) {
        return service.setActive(id, true, auth.getName());
    }
}