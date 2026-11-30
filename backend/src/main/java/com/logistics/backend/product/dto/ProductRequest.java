package com.logistics.backend.product.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 관리자 상품 등록/수정 요청
public record ProductRequest(
        @NotNull(message = "카테고리를 선택해 주세요.")
        Long categoryId,

        @NotBlank(message = "상품 이름을 입력해 주세요.")
        @Size(max = 100, message = "상품 이름은 100자 이하로 입력해 주세요.")
        String name,

        @NotBlank(message = "상품 설명을 입력해 주세요.")
        String description,

        @Min(value = 0, message = "가격은 0원 이상이어야 합니다.")
        @Max(value = 100_000_000, message = "가격이 너무 큽니다.")
        int price,

        @Min(value = 0, message = "할인율은 0% 이상이어야 합니다.")
        @Max(value = 90, message = "할인율은 90% 이하로 입력해 주세요.")
        Integer discountRate, // 할인율 % (선택, 없으면 0)

        String optionName, // 없으면 null
        String imageUrl,   // 없으면 null → 등록할 때 Pixabay 에서 사진을 자동으로 찾아 넣는다

        @Size(max = 100, message = "사진 검색어는 100자 이하로 입력해 주세요.")
        String imageKeyword // 사진 검색어 (선택, 영어 권장). 비어 있으면 상품 이름으로 검색
) {

    public int discountRateOrZero() {
        return (discountRate == null) ? 0 : discountRate;
    }
}
