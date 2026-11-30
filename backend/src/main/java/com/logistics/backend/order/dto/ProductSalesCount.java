package com.logistics.backend.order.dto;

// 상품별 판매 수량 합계 (OrderItemRepository 의 group by 쿼리 결과)
public record ProductSalesCount(
        Long productId,
        Long quantity
) {
}
