package ru.cpp.backend.service;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.cpp.backend.dto.RoleOptionDto;
import ru.cpp.backend.dto.UserAdminDto;
import ru.cpp.backend.dto.UserCreateRequest;
import ru.cpp.backend.entity.AppUser;
import ru.cpp.backend.entity.Role;
import ru.cpp.backend.exception.ApiException;
import ru.cpp.backend.repository.AppUserRepository;
import ru.cpp.backend.repository.RoleRepository;

import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

@Service
public class UserAdminService {

    private static final int BCRYPT_MAX_BYTES = 72;

    private final AppUserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;   // тот самый BCrypt-бин из SecurityConfig

    public UserAdminService(AppUserRepository userRepository,
                            RoleRepository roleRepository,
                            PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public List<UserAdminDto> list() {
        return userRepository.findAllByOrderBySurnameAscNameAsc().stream()
                .map(UserAdminDto::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<RoleOptionDto> roles() {
        return roleRepository.findAll().stream()
                .sorted(Comparator.comparing(Role::getId))
                .map(r -> new RoleOptionDto(r.getId(), r.getCode(), r.getName()))
                .toList();
    }

    @Transactional
    public UserAdminDto create(UserCreateRequest req) {
        Role role = findRole(req.roleId());

        // BCrypt смотрит только первые 72 БАЙТА. Длинный пароль молча обрезался бы
        // (или упал бы с ошибкой), поэтому отсекаем заранее.
        if (req.password().getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES) {
            throw fieldError(HttpStatus.UNPROCESSABLE_ENTITY, "password",
                    "Пароль слишком длинный: не более 72 байт (буква кириллицы занимает 2 байта)");
        }
        if (userRepository.existsByLogin(req.login())) {
            throw fieldError(HttpStatus.CONFLICT, "login", "Пользователь с таким логином уже существует");
        }

        AppUser user = new AppUser();
        user.setSurname(req.surname().trim());
        user.setName(req.name().trim());
        user.setPatronymic(blankToNull(req.patronymic()));
        user.setLogin(req.login());
        // Хешируем. Сам пароль нигде не сохраняется и в ответ не попадает.
        user.setPasswordHash(passwordEncoder.encode(req.password()));
        user.setRole(role);
        user.setActive(true);

        try {
            userRepository.saveAndFlush(user);   // сразу INSERT, чтобы поймать UNIQUE по логину
        } catch (DataIntegrityViolationException e) {
            // Два администратора одновременно создали один логин: exists выше не спас
            throw fieldError(HttpStatus.CONFLICT, "login", "Пользователь с таким логином уже существует");
        }
        return UserAdminDto.from(user);
    }

    @Transactional
    public UserAdminDto changeRole(Integer id, Integer roleId, String actorLogin) {
        AppUser user = findUser(id);
        if (user.getLogin().equals(actorLogin)) {
            throw new ApiException(HttpStatus.CONFLICT, "Нельзя изменить собственную роль");
        }
        user.setRole(findRole(roleId));
        // save() не нужен: сущность управляемая, UPDATE выполнится при коммите (dirty checking)
        return UserAdminDto.from(user);
    }

    @Transactional
    public UserAdminDto setActive(Integer id, boolean active, String actorLogin) {
        AppUser user = findUser(id);
        if (!active && user.getLogin().equals(actorLogin)) {
            throw new ApiException(HttpStatus.CONFLICT, "Нельзя деактивировать самого себя");
        }
        user.setActive(active);
        return UserAdminDto.from(user);
    }

    // ------------------------------------------------------------------ вспомогательное

    private AppUser findUser(Integer id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Пользователь не найден"));
    }

    private Role findRole(Integer id) {
        return roleRepository.findById(id)
                .orElseThrow(() -> fieldError(HttpStatus.UNPROCESSABLE_ENTITY, "roleId", "Роль не найдена"));
    }

    private static String blankToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    private static ApiException fieldError(HttpStatus status, String field, String message) {
        return new ApiException(status, message, Map.of(field, message));
    }
}