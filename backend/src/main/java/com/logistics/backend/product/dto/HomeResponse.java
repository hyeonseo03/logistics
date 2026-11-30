package com.logistics.backend.product.dto;

import java.util.List;

// GET /api/products/home : 홈 화면 상품 섹션 4개
public record HomeResponse(
        List<ProductResponse> deals,  // 오늘의 특가 (할인율 30% 이상, 높은 순 4개)
        List<ProductResponse> best,   // 지금 많이 팔리는 상품 (최근 7일 판매 수량 순 8개)
        List<ProductResponse> sale,   // 세일 중인 상품 (특가 제외, 할인율 높은 순 8개)
        List<ProductResponse> newest  // 신상품 (등록일 최신 순 8개)
) {
}
