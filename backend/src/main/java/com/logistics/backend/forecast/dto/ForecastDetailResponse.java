package com.logistics.backend.forecast.dto;

import java.time.LocalDate;
import java.util.List;

// GET /api/admin/forecasts/{productId} 응답 = 요약 + 14일 예측 + 최근 28일 실제 판매 (그래프용)
// 이 상품의 예측이 없으면 daily = [], status = null (판매 기록은 그대로 보여 준다)
public record ForecastDetailResponse(
        LocalDate baseDate,
        String modelName,
        Long productId,
        String productName,
        String imageUrl,
        long availableStock,
        double forecast7Days,
        double forecast14Days,
        LocalDate stockoutDate,
        Integer daysUntilStockout,
        long reorderQuantity,
        ForecastStatus status,
        List<DailyForecast> daily,
        List<DailySales> recentSales
) {

    public record DailyForecast(LocalDate date, double predictedQuantity) {
    }

    public record DailySales(LocalDate date, long quantity) {
    }
}
