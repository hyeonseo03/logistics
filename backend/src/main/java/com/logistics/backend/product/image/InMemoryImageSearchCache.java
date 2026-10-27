package com.logistics.backend.product.image;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

// 서버 메모리에 저장하는 검색 결과 캐시 (서버를 다시 켜면 비워진다)
// ConcurrentHashMap: 여러 요청이 동시에 읽고 써도 안전한 Map
@Component
public class InMemoryImageSearchCache implements ImageSearchCache {

    private static final Duration TTL = Duration.ofHours(24);

    private record Entry(List<PixabayImage> images, Instant savedAt) {
    }

    private final Map<String, Entry> store = new ConcurrentHashMap<>();

    @Override
    public Optional<List<PixabayImage>> get(String keyword) {
        String key = ImageSearchCache.normalize(keyword);
        Entry entry = store.get(key);
        if (entry == null) {
            return Optional.empty();
        }
        if (entry.savedAt().plus(TTL).isBefore(Instant.now())) {
            store.remove(key); // 24시간이 지났으면 버리고 다시 검색하게 한다
            return Optional.empty();
        }
        return Optional.of(entry.images());
    }

    @Override
    public void put(String keyword, List<PixabayImage> images) {
        store.put(ImageSearchCache.normalize(keyword), new Entry(List.copyOf(images), Instant.now()));
    }
}
