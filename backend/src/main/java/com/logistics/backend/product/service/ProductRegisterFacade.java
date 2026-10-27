package com.logistics.backend.product.service;

import com.logistics.backend.product.dto.ProductRequest;
import com.logistics.backend.product.dto.ProductResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

// 상품 등록 + 사진 자동 넣기 (트랜잭션 바깥에서 동작한다)
//
// 1. productService.create() : 상품을 저장하고 트랜잭션을 끝낸다 (여기서 이미 등록 성공)
// 2. 사진(imageUrl)을 안 보냈으면 Pixabay 검색 결과 1번째 사진을 내려받아 넣는다
//    → 외부 API 가 느리거나 실패해도 상품 등록은 이미 끝났으므로 영향이 없다 (사진이 없으면 프론트는 카테고리 일러스트)
@Service
@RequiredArgsConstructor
public class ProductRegisterFacade {

    private final ProductService productService;
    private final ProductImageSearchService productImageSearchService;

    public ProductResponse create(ProductRequest request) {
        ProductResponse created = productService.create(request);
        if (created.imageUrl() != null || !productImageSearchService.isEnabled()) {
            return created;
        }
        if (productImageSearchService.fillImageIfEmpty(created.id())) {
            return productService.getProduct(created.id()); // 사진이 들어간 최신 상품
        }
        return created;
    }
}
