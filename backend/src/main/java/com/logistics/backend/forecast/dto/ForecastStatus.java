package com.logistics.backend.forecast.dto;

// 품절 위험 상태. enum 순서 = 화면 정렬 순서 (위험 → 주의 → 여유)
public enum ForecastStatus {
    DANGER,  // 품절 예상일이 7일 안 (예측 1~7일째)
    WARNING, // 품절 예상일이 14일 안 (예측 8~14일째)
    SAFE     // 14일 동안 품절 안 됨
}
