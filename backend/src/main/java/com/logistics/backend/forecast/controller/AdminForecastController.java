package com.logistics.backend.forecast.controller;

import com.logistics.backend.forecast.dto.ForecastDetailResponse;
import com.logistics.backend.forecast.dto.ForecastListResponse;
import com.logistics.backend.forecast.dto.ForecastRunResponse;
import com.logistics.backend.forecast.service.ForecastRunService;
import com.logistics.backend.forecast.service.ForecastService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// 관리자 AI 수요 예측 (/api/admin/** 이라 ADMIN 만 들어온다: SecurityConfig)
@RestController
@RequestMapping("/api/admin/forecasts")
@RequiredArgsConstructor
public class AdminForecastController {

    private final ForecastService forecastService;
    private final ForecastRunService forecastRunService;

    // 가장 최근 예측의 상품별 요약 (위험 → 주의 → 여유)
    @GetMapping
    public ForecastListResponse getForecasts() {
        return forecastService.getForecasts();
    }

    // 상품 하나의 상세 (14일 예측 + 최근 28일 실제 판매)
    @GetMapping("/{productId}")
    public ForecastDetailResponse getForecast(@PathVariable Long productId) {
        return forecastService.getForecast(productId);
    }

    // 지금 바로 예측 실행 (Python, 최대 3분)
    @PostMapping("/run")
    public ForecastRunResponse run() {
        return forecastRunService.run();
    }
}
