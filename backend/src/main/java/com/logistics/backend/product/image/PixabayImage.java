package com.logistics.backend.product.image;

// Pixabay 사진 한 장 (응답에서 우리가 쓰는 값만 골라 담는다)
//  previewUrl   : 작은 미리보기 (관리자 화면에서 후보로 보여줄 때)
//  webformatUrl : 상품 사진으로 내려받을 큰 사진 (최대 640px)
//  pageUrl      : Pixabay 의 사진 소개 페이지 (출처 링크)
public record PixabayImage(
        long id,
        String previewUrl,
        String webformatUrl,
        String pageUrl,
        String user,
        String tags
) {
}
