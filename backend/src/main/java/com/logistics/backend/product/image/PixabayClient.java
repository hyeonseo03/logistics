package com.logistics.backend.product.image;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

// Pixabay 사진 검색 API 를 호출하는 클래스 (https://pixabay.com/api/docs/)
//
// - API 키는 환경변수 PIXABAY_API_KEY 로만 받고, 백엔드 안에서만 쓴다 (프론트에 내려주지 않는다)
// - 요청 주소에 키가 들어가므로, 로그에는 key 값을 *** 로 가린 주소만 남긴다
//   (RestClient 예외 메시지에는 키가 들어간 주소가 그대로 들어 있어서 e.getMessage() 도 찍지 않는다)
// - 실패(타임아웃, 4xx/5xx, 결과 0개)해도 예외를 던지지 않고 빈 결과를 돌려준다 → 부르는 쪽이 판단
@Slf4j
@Component
public class PixabayClient {

    private static final String API_URL = "https://pixabay.com/api/";
    private static final Duration TIMEOUT = Duration.ofSeconds(3);
    public static final int MAX_DOWNLOAD_SIZE = 5 * 1024 * 1024; // 5MB (업로드 제한과 같다)

    private final String apiKey;
    private final RestClient restClient;

    public PixabayClient(@Value("${app.pixabay.api-key:}") String apiKey) {
        this.apiKey = apiKey.trim();

        // 연결 3초, 응답 읽기 3초. 리다이렉트(다른 주소로 이동)는 따라가지 않는다 → 허락하지 않은 주소로 새어 나가지 않게
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(TIMEOUT);
        this.restClient = RestClient.builder().requestFactory(requestFactory).build();
    }

    // 키가 설정되어 있을 때만 사진 검색 기능을 쓴다
    public boolean isEnabled() {
        return !apiKey.isEmpty();
    }

    // 검색어로 사진 최대 10장 검색. 한글이 들어 있으면 lang=ko, 아니면 lang=en
    public List<PixabayImage> search(String keyword) {
        if (!isEnabled()) {
            return List.of();
        }
        URI uri = UriComponentsBuilder.fromUriString(API_URL)
                .queryParam("key", apiKey)
                .queryParam("q", keyword)
                .queryParam("image_type", "photo")
                .queryParam("safesearch", "true")
                .queryParam("per_page", 10)
                .queryParam("lang", containsHangul(keyword) ? "ko" : "en")
                .build().encode().toUri();
        return call(uri);
    }

    // Pixabay 사진 id 로 한 장 조회
    public Optional<PixabayImage> findById(long pixabayId) {
        if (!isEnabled()) {
            return Optional.empty();
        }
        URI uri = UriComponentsBuilder.fromUriString(API_URL)
                .queryParam("key", apiKey)
                .queryParam("id", pixabayId)
                .build().encode().toUri();
        return call(uri).stream().findFirst();
    }

    // 사진 파일 내려받기 (5MB 보다 크면 실패). 주소 검사(pixabay.com 인지)는 부르는 쪽에서 먼저 한다
    public Optional<byte[]> download(String url) {
        try {
            byte[] bytes = restClient.get().uri(URI.create(url)).exchange((request, response) -> {
                if (!response.getStatusCode().is2xxSuccessful()) {
                    log.warn("Pixabay 사진 내려받기 실패: status={}", response.getStatusCode().value());
                    return null;
                }
                try (InputStream in = response.getBody()) {
                    return in.readNBytes(MAX_DOWNLOAD_SIZE + 1); // 5MB 를 넘는지 알 수 있게 1바이트 더 읽는다
                }
            });
            if (bytes == null || bytes.length == 0) {
                return Optional.empty();
            }
            if (bytes.length > MAX_DOWNLOAD_SIZE) {
                log.warn("Pixabay 사진이 5MB 를 넘어서 저장하지 않습니다.");
                return Optional.empty();
            }
            return Optional.of(bytes);
        } catch (RuntimeException e) {
            log.warn("Pixabay 사진 내려받기 실패: {}", e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private List<PixabayImage> call(URI uri) {
        try {
            PixabayResponse response = restClient.get().uri(uri).retrieve().body(PixabayResponse.class);
            if (response == null || response.hits() == null) {
                return List.of();
            }
            return response.hits().stream()
                    .map(hit -> new PixabayImage(hit.id(), hit.previewURL(), hit.webformatURL(), hit.pageURL(), hit.user(), hit.tags()))
                    .toList();
        } catch (HttpStatusCodeException e) {
            // 400(잘못된 키), 429(요청이 너무 많음) 등
            log.warn("Pixabay 요청 실패: status={}, url={}", e.getStatusCode().value(), mask(uri));
            return List.of();
        } catch (RuntimeException e) {
            // 타임아웃, 연결 실패, 응답 모양이 다름 등
            log.warn("Pixabay 요청 실패: {}, url={}", e.getClass().getSimpleName(), mask(uri));
            return List.of();
        }
    }

    // 로그용: 주소 안의 key=실제키 를 key=*** 로 바꾼다
    private static String mask(URI uri) {
        return uri.toString().replaceAll("key=[^&]*", "key=***");
    }

    private static boolean containsHangul(String text) {
        return text.codePoints().anyMatch(c -> Character.UnicodeScript.of(c) == Character.UnicodeScript.HANGUL);
    }

    // Pixabay 응답 JSON 중 필요한 칸만 읽는다 (나머지 칸은 무시)
    @JsonIgnoreProperties(ignoreUnknown = true)
    record PixabayResponse(List<Hit> hits) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Hit(long id, String previewURL, String webformatURL, String pageURL, String user, String tags) {
    }
}
