package com.logistics.backend.product.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

// 후보 중 고른 사진으로 저장 요청 { "pixabayId": 123 }
// 사진 "주소"는 받지 않는다. 서버가 이 id 로 Pixabay 에 다시 물어봐서 얻은 주소만 내려받는다 (SSRF 방지)
public record PixabayImageRequest(
        @NotNull(message = "사진을 선택해 주세요.")
        @Positive(message = "사진 id 가 올바르지 않습니다.")
        Long pixabayId
) {
}
