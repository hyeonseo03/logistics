package com.logistics.backend.global.init;

import com.logistics.backend.product.dto.ImageAutoFillResponse;
import com.logistics.backend.product.service.ProductImageSearchService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

// 서버가 시작될 때 사진이 없는 상품에 Pixabay 사진을 자동으로 넣는다
// - app.pixabay.auto-fill-on-startup: true 이고 PIXABAY_API_KEY 가 있을 때만
// - image_url 이 비어 있는 상품만 → 관리자가 올린 사진은 덮어쓰지 않는다
// - 실패해도 서버는 정상적으로 뜬다 (사진이 없으면 프론트가 카테고리 일러스트를 보여준다)
@Slf4j
@Component
@Order(4) // 관리자(1) → 상품·재고(2) → 샘플 주문(3) 다음에 실행
public class ProductImageBackfillRunner implements CommandLineRunner {

    private final ProductImageSearchService productImageSearchService;
    private final boolean autoFillOnStartup;

    public ProductImageBackfillRunner(ProductImageSearchService productImageSearchService,
                                      @Value("${app.pixabay.auto-fill-on-startup:false}") boolean autoFillOnStartup) {
        this.productImageSearchService = productImageSearchService;
        this.autoFillOnStartup = autoFillOnStartup;
    }

    @Override
    public void run(String... args) {
        if (!autoFillOnStartup) {
            return;
        }
        if (!productImageSearchService.isEnabled()) {
            log.info("PIXABAY_API_KEY 가 없어 상품 사진 자동 채움을 건너뜁니다.");
            return;
        }
        try {
            ImageAutoFillResponse result = productImageSearchService.fillAllMissing();
            log.info("사진 자동 채움: 성공 {}개, 실패 {}개", result.filled(), result.failed());
        } catch (RuntimeException e) {
            log.warn("사진 자동 채움 중 문제가 생겼습니다: {}", e.getClass().getSimpleName());
        }
    }
}
