package com.logistics.backend.product.service;

import com.logistics.backend.product.image.PixabayImage;

import java.util.List;

// 테스트에서 package-private 메서드(rankByFocusWord)를 부르기 위한 다리
public final class ProductImageSearchServiceTestAccess {

    private ProductImageSearchServiceTestAccess() {
    }

    public static List<PixabayImage> rank(List<PixabayImage> results, String keyword) {
        return ProductImageSearchService.rankByFocusWord(results, keyword);
    }
}
