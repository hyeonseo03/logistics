package com.logistics.backend.product.image;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

// 사진 검색 결과 캐시. Pixabay 는 같은 검색 결과를 24시간 저장해 두고 다시 쓰라고 안내한다
// 지금은 서버 메모리에 저장하는 InMemoryImageSearchCache 를 쓰고, 서버가 여러 대가 되면 Redis 구현으로 바꿀 수 있게 인터페이스로 나눴다
public interface ImageSearchCache {

    // 저장된 결과가 있고 아직 24시간이 안 지났으면 돌려준다
    Optional<List<PixabayImage>> get(String keyword);

    void put(String keyword, List<PixabayImage> images);

    // 캐시 키: 대소문자·공백 차이를 없앤 검색어 ("  Hair   Dryer " → "hair dryer")
    static String normalize(String keyword) {
        return keyword.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }
}
