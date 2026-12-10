package ru.cpp.backend.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import ru.cpp.backend.dto.RoleOptionDto;
import ru.cpp.backend.dto.UserAdminDto;
import ru.cpp.backend.dto.UserCreateRequest;
import ru.cpp.backend.dto.UserRoleRequest;
import ru.cpp.backend.service.UserAdminService;

import java.util.List;
import java.util.Map;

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

    // Явно закрываем удаление: без этого метода URL /api/users/{id} не существует
    // ни для одного HTTP-метода, и Spring отвечает 404 вместо 405.
    // Требование «пользователей удалять нельзя» теперь видно в коде и в API.
    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, String>> deleteNotAllowed(@PathVariable Integer id) {
        return ResponseEntity
                .status(HttpStatus.METHOD_NOT_ALLOWED)   // 405
                .header("Allow", "GET, POST, PATCH")     // по стандарту HTTP 405 сообщает допустимые методы
                .body(Map.of("message",
                        "Удаление пользователей не предусмотрено. Используйте деактивацию."));
    }
}