package com.logistics.backend.forecast.entity;

import com.logistics.backend.product.entity.Product;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

// AI 판매량 예측 한 줄 = "상품 하나 × 날짜 하루" 의 예상 판매 개수
// 이 테이블은 Python(ai/src/predict_daily.py)이 매일 채운다. 백엔드는 읽기만 한다 (docs/AI_FORECAST.md 5번)
@Entity
@Table(name = "demand_forecasts",
        indexes = @Index(name = "idx_demand_forecasts_base_date_product", columnList = "base_date, product_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DemandForecast {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(name = "base_date", nullable = false)
    private LocalDate baseDate; // 예측을 만든 기준일 (이날부터 14일 예측)

    @Column(name = "forecast_date", nullable = false)
    private LocalDate forecastDate; // 예측 대상 날짜 (baseDate ~ baseDate + 13)

    @Column(name = "predicted_quantity", nullable = false)
    private double predictedQuantity; // 그날 예상 판매 개수 (소수)

    @Column(name = "model_name", nullable = false, length = 50)
    private String modelName; // "dlinear+attention" (시연 데이터면 "(demo)" 가 붙음)

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    // 테스트에서 예측 행을 직접 넣을 때 쓴다 (실제 서비스에서는 Python 이 넣는다)
    public DemandForecast(Product product, LocalDate baseDate, LocalDate forecastDate, double predictedQuantity,
                          String modelName, LocalDateTime createdAt) {
        this.product = product;
        this.baseDate = baseDate;
        this.forecastDate = forecastDate;
        this.predictedQuantity = predictedQuantity;
        this.modelName = modelName;
        this.createdAt = createdAt;
    }
}
