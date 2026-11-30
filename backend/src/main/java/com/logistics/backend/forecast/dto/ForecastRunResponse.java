package com.logistics.backend.forecast.dto;

import java.time.LocalDate;

// POST /api/admin/forecasts/run 응답: 새로 만든 예측의 기준일과 저장된 행 수
public record ForecastRunResponse(
        LocalDate baseDate,
        long rows
) {
}
