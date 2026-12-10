package ru.cpp.backend.dto;

import java.util.List;

public record IncidentsRequest(List<IncidentItem> items) {}