package com.logistics.backend.forecast.service;

import com.logistics.backend.forecast.dto.ForecastDetailResponse;
import com.logistics.backend.forecast.dto.ForecastDetailResponse.DailyForecast;
import com.logistics.backend.forecast.dto.ForecastDetailResponse.DailySales;
import com.logistics.backend.forecast.dto.ForecastListResponse;
import com.logistics.backend.forecast.dto.ForecastStatus;
import com.logistics.backend.forecast.dto.ForecastSummaryResponse;
import com.logistics.backend.forecast.entity.DemandForecast;
import com.logistics.backend.forecast.repository.DemandForecastRepository;
import com.logistics.backend.global.exception.BusinessException;
import com.logistics.backend.global.exception.ErrorCode;
import com.logistics.backend.inventory.dto.ProductStockTotal;
import com.logistics.backend.inventory.repository.InventoryRepository;
import com.logistics.backend.order.entity.OrderItem;
import com.logistics.backend.order.entity.OrderStatus;
import com.logistics.backend.order.repository.OrderItemRepository;
import com.logistics.backend.product.entity.Product;
import com.logistics.backend.product.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

// AI 판매량 예측 결과 + 지금 재고 → 품절 예상일 · 보충 추천 수량 · 상태 (docs/AI_FORECAST.md 6번)
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ForecastService {

    static final int SHORT_DAYS = 7;        // 7일 예상 판매, DANGER 기준
    static final int RECENT_SALES_DAYS = 28; // 상세 그래프에 보여 줄 실제 판매 기간

    // 판매 기록에서 빼는 주문 (Python 예측과 같은 기준)
    private static final Set<OrderStatus> EXCLUDED_STATUSES = EnumSet.of(OrderStatus.CANCELED, OrderStatus.RETURNED);

    // 정렬: 위험 → 주의 → 여유, 같은 상태면 품절 예상일이 빠른 순 (없으면 뒤로), 그다음 상품 id 순
    private static final Comparator<ForecastSummaryResponse> SUMMARY_ORDER =
            Comparator.comparing(ForecastSummaryResponse::status)
                    .thenComparing(ForecastSummaryResponse::stockoutDate, Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(ForecastSummaryResponse::productId);

    private final DemandForecastRepository forecastRepository;
    private final InventoryRepository inventoryRepository;
    private final ProductRepository productRepository;
    private final OrderItemRepository orderItemRepository;

    // 가장 최근 기준일의 상품별 요약 목록
    public ForecastListResponse getForecasts() {
        Optional<LocalDate> latest = forecastRepository.findLatestBaseDate();
        if (latest.isEmpty()) {
            return new ForecastListResponse(null, null, List.of()); // 아직 예측을 한 번도 안 돌림 → 빈 목록 (에러 아님)
        }
        LocalDate baseDate = latest.get();
        List<DemandForecast> rows = forecastRepository.findAllByBaseDateWithProduct(baseDate);

        // 상품별로 묶기 (쿼리가 상품 → 날짜 순이라 순서가 유지된다)
        Map<Long, List<DemandForecast>> byProduct = new LinkedHashMap<>();
        for (DemandForecast row : rows) {
            byProduct.computeIfAbsent(row.getProduct().getId(), key -> new ArrayList<>()).add(row);
        }

        // 상품별 판매 가능 재고 (group by 쿼리 한 번)
        Map<Long, Long> stockByProduct = new LinkedHashMap<>();
        for (ProductStockTotal total : inventoryRepository.sumTotalStockGroupByProduct()) {
            stockByProduct.put(total.productId(), total.totalStock());
        }

        List<ForecastSummaryResponse> items = new ArrayList<>();
        for (List<DemandForecast> productRows : byProduct.values()) {
            Product product = productRows.get(0).getProduct();
            long stock = stockByProduct.getOrDefault(product.getId(), 0L);
            items.add(summarize(product, baseDate, productRows, stock));
        }
        items.sort(SUMMARY_ORDER);

        String modelName = rows.isEmpty() ? null : rows.get(0).getModelName();
        return new ForecastListResponse(baseDate, modelName, items);
    }

    // 상품 하나의 상세: 요약 + 14일 예측 + 최근 28일 실제 판매
    public ForecastDetailResponse getForecast(Long productId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
        LocalDate baseDate = forecastRepository.findLatestBaseDate().orElse(null);
        List<DemandForecast> rows = (baseDate == null)
                ? List.of()
                : forecastRepository.findAllByBaseDateAndProductIdOrderByForecastDate(baseDate, productId);
        long stock = inventoryRepository.sumTotalStockByProductId(productId);

        List<DailyForecast> daily = rows.stream()
                .map(row -> new DailyForecast(row.getForecastDate(), round(row.getPredictedQuantity())))
                .toList();
        // 예측 시작일 바로 전날까지 28일 (그래프에서 실제 판매 → 예측이 이어지게). 예측이 없으면 오늘까지
        LocalDate salesEnd = (baseDate == null) ? LocalDate.now().plusDays(1) : baseDate;
        List<DailySales> recentSales = recentSales(productId, salesEnd);

        if (rows.isEmpty()) {
            return new ForecastDetailResponse(baseDate, null, product.getId(), product.getName(), product.getImageUrl(),
                    stock, 0, 0, null, null, 0, null, daily, recentSales);
        }
        ForecastSummaryResponse s = summarize(product, baseDate, rows, stock);
        return new ForecastDetailResponse(baseDate, rows.get(0).getModelName(),
                s.productId(), s.productName(), s.imageUrl(), s.availableStock(),
                s.forecast7Days(), s.forecast14Days(), s.stockoutDate(), s.daysUntilStockout(),
                s.reorderQuantity(), s.status(), daily, recentSales);
    }

    // ───────── 계산 규칙 (문서 6번) ─────────
    // rows 는 날짜 순 14일 예측, stock 은 판매 가능 재고
    ForecastSummaryResponse summarize(Product product, LocalDate baseDate, List<DemandForecast> rows, long stock) {
        double sum7 = 0;
        double sum14 = 0;
        double cumulative = 0;          // 첫날부터 더해 온 예상 판매
        LocalDate stockoutDate = null;  // 누적 판매가 재고를 처음 넘는 날
        for (int i = 0; i < rows.size(); i++) {
            double quantity = rows.get(i).getPredictedQuantity();
            if (i < SHORT_DAYS) {
                sum7 += quantity;
            }
            sum14 += quantity;
            cumulative += quantity;
            if (stockoutDate == null && cumulative > stock) {
                stockoutDate = rows.get(i).getForecastDate();
            }
        }

        Integer daysUntilStockout = (stockoutDate == null)
                ? null
                : (int) ChronoUnit.DAYS.between(baseDate, stockoutDate);
        long reorderQuantity = Math.max(0, (long) Math.ceil(sum14 - stock));

        ForecastStatus status;
        if (daysUntilStockout == null) {
            status = ForecastStatus.SAFE;
        } else if (daysUntilStockout < SHORT_DAYS) { // 0~6 = 예측 1~7일째
            status = ForecastStatus.DANGER;
        } else {
            status = ForecastStatus.WARNING;
        }

        return new ForecastSummaryResponse(product.getId(), product.getName(), product.getImageUrl(), stock,
                round(sum7), round(sum14), stockoutDate, daysUntilStockout, reorderQuantity, status);
    }

    // [end - 28일, end) 의 날짜별 판매 개수. 판매가 없는 날은 0
    private List<DailySales> recentSales(Long productId, LocalDate end) {
        LocalDate start = end.minusDays(RECENT_SALES_DAYS);
        List<OrderItem> items = orderItemRepository.findSoldItemsByProduct(
                productId, EXCLUDED_STATUSES, start.atStartOfDay(), end.atStartOfDay());

        Map<LocalDate, Long> byDate = new LinkedHashMap<>();
        for (LocalDate day = start; day.isBefore(end); day = day.plusDays(1)) {
            byDate.put(day, 0L); // 먼저 28일을 0으로 채워 두고
        }
        for (OrderItem item : items) {
            byDate.merge(item.getOrder().getCreatedAt().toLocalDate(), (long) item.getQuantity(), Long::sum); // 판매를 더한다
        }
        return byDate.entrySet().stream()
                .map(e -> new DailySales(e.getKey(), e.getValue()))
                .toList();
    }

    // 화면용으로 소수 둘째 자리까지 (계산은 반올림 전 값으로 한다)
    private static double round(double value) {
        return Math.round(value * 100) / 100.0;
    }
}
