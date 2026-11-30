package com.logistics.backend.product.service;

import com.logistics.backend.cart.repository.CartItemRepository;
import com.logistics.backend.category.entity.Category;
import com.logistics.backend.category.repository.CategoryRepository;
import com.logistics.backend.forecast.repository.DemandForecastRepository;
import com.logistics.backend.global.exception.BusinessException;
import com.logistics.backend.global.exception.ErrorCode;
import com.logistics.backend.inventory.dto.ProductStockTotal;
import com.logistics.backend.inventory.repository.InventoryRepository;
import com.logistics.backend.order.repository.OrderItemRepository;
import com.logistics.backend.product.dto.ProductRequest;
import com.logistics.backend.product.dto.ProductResponse;
import com.logistics.backend.product.entity.Product;
import com.logistics.backend.product.repository.ProductRepository;
import com.logistics.backend.product.repository.RestockAlertRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.logistics.backend.order.entity.OrderStatus;
import com.logistics.backend.product.dto.HomeResponse;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProductService {

    private final ProductRepository productRepository;
    private final InventoryRepository inventoryRepository;
    private final CategoryRepository categoryRepository;
    private final CartItemRepository cartItemRepository;
    private final OrderItemRepository orderItemRepository;
    private final RestockAlertRepository restockAlertRepository;
    private final DemandForecastRepository demandForecastRepository;

    static final int DEAL_MIN_DISCOUNT = 30; // 이 할인율 이상이면 "오늘의 특가" 후보
    static final int DEAL_COUNT = 4;
    static final int SECTION_COUNT = 8;      // 홈 화면 섹션마다 보여줄 상품 수
    static final int BEST_DAYS = 7;          // "지금 많이 팔리는" 기준 기간
    private static final Set<OrderStatus> EXCLUDED_STATUSES = EnumSet.of(OrderStatus.CANCELED, OrderStatus.RETURNED);

    public List<ProductResponse> getProducts(Long categoryId) {
        List<Product> products = (categoryId == null)
                ? productRepository.findAllWithCategory()
                : productRepository.findAllWithCategoryByCategoryId(categoryId);

        // 상품마다 재고 쿼리를 날리지 않고(N+1 방지), 합계 쿼리 한 번으로 "상품 id → 재고 합계" 표를 만든다
        Map<Long, Long> totalStockByProductId = inventoryRepository.sumTotalStockGroupByProduct().stream()
                .collect(Collectors.toMap(ProductStockTotal::productId, ProductStockTotal::totalStock));

        return products.stream()
                .map(product -> ProductResponse.from(
                        product,
                        totalStockByProductId.getOrDefault(product.getId(), 0L) // 재고가 한 줄도 없으면 0
                ))
                .toList();
    }

    // 홈 화면: 오늘의 특가 · 지금 많이 팔리는 상품 · 세일 · 신상품 (상품이 많지 않아 전부 읽어서 자바로 고른다)
    public HomeResponse getHome() {
        List<ProductResponse> all = getProducts(null);
        List<ProductResponse> inStock = all.stream().filter(p -> p.totalStock() > 0).toList();

        // 오늘의 특가: 할인율 30% 이상, 할인율 높은 순 4개
        List<ProductResponse> deals = inStock.stream()
                .filter(p -> p.discountRate() >= DEAL_MIN_DISCOUNT)
                .sorted(Comparator.comparingInt(ProductResponse::discountRate).reversed())
                .limit(DEAL_COUNT)
                .toList();
        Set<Long> dealIds = deals.stream().map(ProductResponse::id).collect(Collectors.toSet());

        // 세일: 할인 중인 나머지 상품, 할인율 높은 순
        List<ProductResponse> sale = inStock.stream()
                .filter(p -> p.discountRate() > 0 && !dealIds.contains(p.id()))
                .sorted(Comparator.comparingInt(ProductResponse::discountRate).reversed())
                .limit(SECTION_COUNT)
                .toList();

        // 신상품: 등록일 최신 순
        List<ProductResponse> newest = all.stream()
                .sorted(Comparator.comparing(ProductResponse::createdAt).reversed())
                .limit(SECTION_COUNT)
                .toList();

        return new HomeResponse(deals, getBest(SECTION_COUNT), sale, newest);
    }

    // 지금 많이 팔리는 상품: 최근 7일 판매 수량 순 (취소·회수완료 주문 제외). 판매가 없는 상품은 빠진다
    public List<ProductResponse> getBest(int limit) {
        Map<Long, ProductResponse> byId = getProducts(null).stream()
                .collect(Collectors.toMap(ProductResponse::id, p -> p));
        LocalDateTime since = LocalDate.now().minusDays(BEST_DAYS).atStartOfDay();
        return orderItemRepository.sumQuantityGroupByProductSince(since, EXCLUDED_STATUSES).stream()
                .map(row -> byId.get(row.productId()))
                .filter(Objects::nonNull)
                .limit(limit)
                .toList();
    }

    public ProductResponse getProduct(Long id) {
        Product product = productRepository.findByIdWithCategory(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND, "상품을 찾을 수 없습니다. id=" + id));

        return ProductResponse.from(product, inventoryRepository.sumTotalStockByProductId(id));
    }

    // ───────── 관리자 ─────────

    @Transactional
    public ProductResponse create(ProductRequest request) {
        Product product = productRepository.save(new Product(
                findCategory(request.categoryId()),
                request.name().trim(),
                request.description().trim(),
                request.price(),
                blankToNull(request.optionName()),
                blankToNull(request.imageUrl()),
                blankToNull(request.imageKeyword()),
                LocalDateTime.now()
        ));
        product.changeDiscountRate(request.discountRateOrZero());
        return ProductResponse.from(product, 0); // 새 상품은 재고가 없다 (재고 조정 API 로 넣는다)
    }

    @Transactional
    public ProductResponse update(Long id, ProductRequest request) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
        product.update(
                findCategory(request.categoryId()),
                request.name().trim(),
                request.description().trim(),
                request.price(),
                blankToNull(request.optionName()),
                blankToNull(request.imageUrl()),
                blankToNull(request.imageKeyword())
        );
        product.changeDiscountRate(request.discountRateOrZero());
        return ProductResponse.from(product, inventoryRepository.sumTotalStockByProductId(id));
    }

    // 삭제: 주문된 적 있는 상품은 주문 내역이 깨지므로 지우지 않는다 (409)
    // 주문 이력이 없으면 장바구니·재입고 알림·재고 행을 먼저 지우고 상품을 지운다
    @Transactional
    public void delete(Long id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
        if (orderItemRepository.existsByProductId(id)) {
            throw new BusinessException(ErrorCode.PRODUCT_IN_USE);
        }
        cartItemRepository.deleteAllByProductId(id);
        restockAlertRepository.deleteAllByProductId(id);
        inventoryRepository.deleteAllByProductId(id);
        demandForecastRepository.deleteAllByProductId(id);
        productRepository.delete(product);
    }

    private Category findCategory(Long categoryId) {
        return categoryRepository.findById(categoryId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CATEGORY_NOT_FOUND));
    }

    private String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
