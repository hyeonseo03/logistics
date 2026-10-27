package com.logistics.backend.product.dto;

// 사진 자동 채우기 결과: 사진을 넣은 상품 수, 못 넣은 상품 수
public record ImageAutoFillResponse(int filled, int failed) {
}
