package com.logistics.backend.product.service;

import com.logistics.backend.global.exception.BusinessException;
import com.logistics.backend.global.exception.ErrorCode;
import com.logistics.backend.product.dto.ImageAutoFillResponse;
import com.logistics.backend.product.dto.ImageCandidateResponse;
import com.logistics.backend.product.dto.ProductResponse;
import com.logistics.backend.product.entity.Product;
import com.logistics.backend.product.image.ImageSearchCache;
import com.logistics.backend.product.image.PixabayClient;
import com.logistics.backend.product.image.PixabayImage;
import com.logistics.backend.product.repository.ProductRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

// Pixabay 로 상품 사진 찾기·저장하기
//
// 이 클래스에는 일부러 @Transactional 을 붙이지 않았다.
// 외부 API 호출(검색·내려받기)은 몇 초가 걸릴 수 있는데, 그동안 DB 트랜잭션(=DB 연결)을 잡고 있으면 다른 요청이 기다리게 된다.
// 그래서 "검색·내려받기는 트랜잭션 밖에서 → 저장만 짧은 트랜잭션(ProductImageService)" 순서로 처리한다
@Slf4j
@Service
public class ProductImageSearchService {

    private static final int CANDIDATE_COUNT = 3;
    private static final int MAX_KEYWORD_LENGTH = 100; // Pixabay 검색어 최대 길이
    // 내려받기를 허락하는 주소: https 이고 호스트가 Pixabay 일 때만
    private static final Set<String> ALLOWED_HOSTS = Set.of("pixabay.com", "cdn.pixabay.com");

    private final PixabayClient pixabayClient;
    private final ImageSearchCache searchCache;
    private final ProductRepository productRepository;
    private final ProductImageService productImageService;
    private final long requestDelayMillis; // 자동 채우기에서 요청 사이에 쉬는 시간 (Pixabay 요청 제한 대비)

    public ProductImageSearchService(PixabayClient pixabayClient,
                                     ImageSearchCache searchCache,
                                     ProductRepository productRepository,
                                     ProductImageService productImageService,
                                     @Value("${app.pixabay.request-delay-ms:700}") long requestDelayMillis) {
        this.pixabayClient = pixabayClient;
        this.searchCache = searchCache;
        this.productRepository = productRepository;
        this.productImageService = productImageService;
        this.requestDelayMillis = requestDelayMillis;
    }

    public boolean isEnabled() {
        return pixabayClient.isEnabled();
    }

    // 사진 후보 3장. 검색어: 요청 keyword → 상품의 imageKeyword → 상품 이름
    public List<ImageCandidateResponse> getCandidates(Long productId, String keyword) {
        requireEnabled();
        Product product = findProduct(productId);

        String query = (keyword != null && !keyword.isBlank()) ? keyword : keywordOf(product);
        return rankByFocusWord(search(query), query).stream()
                .limit(CANDIDATE_COUNT)
                .map(ImageCandidateResponse::from)
                .toList();
    }

    // 관리자가 후보에서 고른 사진으로 바꾼다 (이미 사진이 있어도 바꾼다)
    public ProductResponse applyPixabayImage(Long productId, long pixabayId) {
        requireEnabled();
        findProduct(productId); // 없는 상품이면 Pixabay 를 부르기 전에 404

        // 프론트가 보낸 주소가 아니라, Pixabay 에 id 로 다시 물어봐서 얻은 주소만 쓴다
        PixabayImage image = pixabayClient.findById(pixabayId)
                .orElseThrow(() -> new BusinessException(ErrorCode.IMAGE_DOWNLOAD_FAILED, "Pixabay 에서 사진을 찾지 못했습니다."));
        byte[] bytes = download(image)
                .orElseThrow(() -> new BusinessException(ErrorCode.IMAGE_DOWNLOAD_FAILED));

        try {
            return productImageService.saveImage(productId, bytes, extensionOf(image));
        } catch (BusinessException e) {
            if (e.getErrorCode() == ErrorCode.INVALID_IMAGE || e.getErrorCode() == ErrorCode.IMAGE_TOO_LARGE) {
                // 받은 파일이 jpg/png/webp 가 아니거나 너무 큼 → 관리자 잘못이 아니므로 400 대신 502
                throw new BusinessException(ErrorCode.IMAGE_DOWNLOAD_FAILED);
            }
            throw e;
        }
    }

    // 사진이 없는 상품 하나에 검색 결과 1번째 사진을 넣는다. 실패해도 예외를 던지지 않고 false
    public boolean fillImageIfEmpty(Long productId) {
        try {
            Optional<Product> product = productRepository.findById(productId);
            if (!isEnabled() || product.isEmpty() || product.get().getImageUrl() != null) {
                return false;
            }
            String query = keywordOf(product.get());
            List<PixabayImage> results = rankByFocusWord(search(query), query);
            if (results.isEmpty()) {
                return false;
            }
            PixabayImage first = results.get(0);
            Optional<byte[]> bytes = download(first);
            return bytes.isPresent() && productImageService.saveImageIfEmpty(productId, bytes.get(), extensionOf(first));
        } catch (RuntimeException e) {
            log.warn("상품 사진 자동 채우기 실패: productId={}, {}", productId, e.getClass().getSimpleName());
            return false;
        }
    }

    // 사진이 없는 상품 전부 채우기 (관리자 버튼, 서버 시작 시)
    public ImageAutoFillResponse fillAllMissing() {
        requireEnabled();
        List<Product> targets = productRepository.findAllByImageUrlIsNullOrderById();

        int filled = 0;
        int failed = 0;
        for (int i = 0; i < targets.size(); i++) {
            if (i > 0) {
                pause(); // 분당 요청 제한에 걸리지 않게 조금씩 쉬면서 요청한다
            }
            if (fillImageIfEmpty(targets.get(i).getId())) {
                filled++;
            } else {
                failed++;
            }
        }
        return new ImageAutoFillResponse(filled, failed);
    }

    // 검색 (24시간 캐시 → 없으면 Pixabay). 같은 사진은 한 번만, 결과가 없으면 캐시에 넣지 않는다
    private List<PixabayImage> search(String keyword) {
        String query = keyword.trim();
        if (query.length() > MAX_KEYWORD_LENGTH) {
            query = query.substring(0, MAX_KEYWORD_LENGTH);
        }
        Optional<List<PixabayImage>> cached = searchCache.get(query);
        if (cached.isPresent()) {
            return cached.get();
        }

        Map<Long, PixabayImage> unique = new LinkedHashMap<>(); // 순서는 유지하면서 id 중복 제거
        for (PixabayImage image : pixabayClient.search(query)) {
            unique.putIfAbsent(image.id(), image);
        }
        List<PixabayImage> results = List.copyOf(unique.values());
        if (!results.isEmpty()) {
            searchCache.put(query, results);
        }
        return results;
    }

    // 검색어의 첫 단어 = 사진에 꼭 보여야 하는 물건 (예: "kibble dog food" → kibble)
    // Pixabay 는 "dog food" 로 찾으면 사료보다 강아지 사진을 먼저 주는 경우가 많다.
    // 그래서 태그에 첫 단어가 들어 있는 사진을 앞으로 보낸다 (나머지 순서는 Pixabay 순서 그대로)
    static List<PixabayImage> rankByFocusWord(List<PixabayImage> results, String keyword) {
        String[] words = keyword.trim().toLowerCase(Locale.ROOT).split("\\s+");
        String focus = words[0];
        List<PixabayImage> matched = new ArrayList<>();
        List<PixabayImage> others = new ArrayList<>();
        for (PixabayImage image : results) {
            String tags = (image.tags() == null) ? "" : image.tags().toLowerCase(Locale.ROOT);
            if (!focus.isEmpty() && tags.contains(focus)) {
                matched.add(image);
            } else {
                others.add(image);
            }
        }
        matched.addAll(others);
        return matched;
    }

    // Pixabay 주소인지 확인한 다음에만 내려받는다 (다른 주소면 요청하지 않는다)
    private Optional<byte[]> download(PixabayImage image) {
        String url = image.webformatUrl();
        if (!isAllowedUrl(url)) {
            log.warn("Pixabay 가 아닌 사진 주소라서 내려받지 않습니다: pixabayId={}", image.id());
            return Optional.empty();
        }
        return pixabayClient.download(url);
    }

    static boolean isAllowedUrl(String url) {
        if (url == null) {
            return false;
        }
        try {
            URI uri = new URI(url);
            return "https".equalsIgnoreCase(uri.getScheme())
                    && uri.getHost() != null
                    && ALLOWED_HOSTS.contains(uri.getHost().toLowerCase(Locale.ROOT))
                    && uri.getUserInfo() == null  // "https://pixabay.com@다른곳/" 같은 속임수 막기
                    && uri.getPort() == -1;
        } catch (Exception e) {
            return false;
        }
    }

    private String keywordOf(Product product) {
        return (product.getImageKeyword() != null) ? product.getImageKeyword() : product.getName();
    }

    // 주소 끝의 확장자 (없으면 jpg 로 보고, 진짜 형식은 저장할 때 매직 넘버로 다시 확인한다)
    private String extensionOf(PixabayImage image) {
        String extension = ProductImageService.extensionOf(URI.create(image.webformatUrl()).getPath());
        return extension.isEmpty() ? "jpg" : extension;
    }

    private Product findProduct(Long productId) {
        return productRepository.findById(productId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
    }

    private void requireEnabled() {
        if (!isEnabled()) {
            throw new BusinessException(ErrorCode.IMAGE_SEARCH_UNAVAILABLE);
        }
    }

    private void pause() {
        if (requestDelayMillis <= 0) {
            return;
        }
        try {
            Thread.sleep(requestDelayMillis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
