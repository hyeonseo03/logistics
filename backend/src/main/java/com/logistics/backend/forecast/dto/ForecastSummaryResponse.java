package com.logistics.backend.forecast.dto;

import java.time.LocalDate;

// 상품 하나의 예측 요약 (관리자 예측 표의 한 줄)
public record ForecastSummaryResponse(
        Long productId,
        String productName,
        String imageUrl,
        long availableStock,       // 판매 가능 재고 (모든 센터 합)
        double forecast7Days,      // 앞으로 7일 예상 판매
        double forecast14Days,     // 앞으로 14일 예상 판매
        LocalDate stockoutDate,    // 품절 예상일 (14일 안에 안 떨어지면 null)
        Integer daysUntilStockout, // 기준일로부터 며칠 뒤 품절 (0 = 기준일 당일). 없으면 null
        long reorderQuantity,      // 보충 추천 수량
        ForecastStatus status
) {
}
