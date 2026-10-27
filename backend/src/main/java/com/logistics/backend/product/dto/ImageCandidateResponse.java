package com.logistics.backend.product.dto;

import com.logistics.backend.product.image.PixabayImage;

// 관리자 화면에 보여줄 사진 후보 한 장
//  previewUrl: Pixabay 미리보기 주소 (고르기 전에 보는 용도. 상품 사진으로 저장할 때는 서버가 내려받는다)
//  pageUrl   : 출처(Pixabay 사진 페이지), author: 사진을 올린 사람
public record ImageCandidateResponse(
        long pixabayId,
        String previewUrl,
        String pageUrl,
        String author
) {

    public static ImageCandidateResponse from(PixabayImage image) {
        return new ImageCandidateResponse(image.id(), image.previewUrl(), image.pageUrl(), image.user());
    }
}
