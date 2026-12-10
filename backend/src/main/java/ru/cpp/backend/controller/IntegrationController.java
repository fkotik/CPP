package ru.cpp.backend.controller;

import org.springframework.web.bind.annotation.*;
import ru.cpp.backend.dto.*;
import ru.cpp.backend.service.IntegrationService;

/**
 * Эндпоинты для Ситуационного центра. Защищены X-API-Key (см. IntegrationSecurityConfig),
 * а не пользовательской сессией. Фронтенд эти URL не использует.
 */
@RestController
@RequestMapping("/api/integration")
public class IntegrationController {

    private final IntegrationService service;

    public IntegrationController(IntegrationService service) {
        this.service = service;
    }

    /** Приём показателей. Всегда 200 с отчётом по пачке, если сам запрос корректен. */
    @PostMapping("/indicators")
    public IntegrationResult indicators(@RequestBody IndicatorsRequest request) {
        return service.saveIndicators(request.items());
    }

    /** Приём инцидентов (создание или обновление статуса). */
    @PostMapping("/incidents")
    public IntegrationResult incidents(@RequestBody IncidentsRequest request) {
        return service.saveIncidents(request.items());
    }
}