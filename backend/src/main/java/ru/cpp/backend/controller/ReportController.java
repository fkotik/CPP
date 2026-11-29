package ru.cpp.backend.controller;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.cpp.backend.dto.ReportDto;
import ru.cpp.backend.service.ReportService;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    // GET /api/reports/summary?from=2025-01-01&to=2025-12-31 - оба параметра обязательны
    @GetMapping("/summary")
    @PreAuthorize("hasRole('MANAGER')")
    public ReportDto summary(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reportService.build(from, to);
    }

    // Файл для скачивания. Возвращаем байты и сами выставляем заголовки.
    @GetMapping("/summary/export")
    @PreAuthorize("hasRole('MANAGER')")
    public ResponseEntity<byte[]> export(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        String csv = reportService.exportCsv(from, to);
        // \uFEFF - BOM (метка порядка байтов): по ней Excel понимает, что файл в UTF-8
        byte[] body = ("\uFEFF" + csv).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, "text/csv; charset=UTF-8")
                // attachment = браузер скачает файл, а не покажет на странице
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"report_" + from + "_" + to + ".csv\"")
                .body(body);
    }
}