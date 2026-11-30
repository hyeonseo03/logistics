package com.logistics.backend.forecast.dto;

import java.time.LocalDate;
import java.util.List;

// GET /api/admin/forecasts 응답. 예측이 없으면 baseDate = null, modelName = null, items = []
public record ForecastListResponse(
        LocalDate baseDate,
        String modelName,
        List<ForecastSummaryResponse> items
) {
}
