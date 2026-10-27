package com.logistics.backend.product;

import com.jayway.jsonpath.JsonPath;
import com.logistics.backend.TestAuth;
import com.logistics.backend.TestFixtures;
import com.logistics.backend.global.init.ProductImageBackfillRunner;
import com.logistics.backend.product.entity.Product;
import com.logistics.backend.product.image.PixabayClient;
import com.logistics.backend.product.image.PixabayImage;
import com.logistics.backend.product.repository.ProductRepository;
import com.logistics.backend.product.service.ProductImageSearchService;
import com.logistics.backend.user.entity.Role;
import com.logistics.backend.user.entity.User;
import com.logistics.backend.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.logistics.backend.TestAuth.signupAndLogin;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Pixabay 사진 자동 검색: 후보 3장, id 로 저장, 주소 검사(SSRF), 키 없음 503, 권한, 등록 시 자동, 시작 시 자동 채움
// 실제 Pixabay 는 부르지 않는다. PixabayClient 를 가짜(Mock)로 바꾸고 "이렇게 대답한다"고 정해 둔다
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestFixtures.class)
class PixabayImageTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13, 'I', 'H', 'D', 'R'};
    private static final byte[] JPG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F'};

    @MockitoBean private PixabayClient pixabayClient; // 가짜 Pixabay (기본값: isEnabled()=false, 검색 결과 없음)

    @Autowired private MockMvc mockMvc;
    @Autowired private TestFixtures fixtures;
    @Autowired private UserRepository userRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ProductImageSearchService productImageSearchService;

    private String adminToken;

    @BeforeEach
    void createAdmin() throws Exception {
        String email = "admin-" + UUID.randomUUID() + "@example.com";
        userRepository.save(new User(email, passwordEncoder.encode("admin-password"), "관리자", "010-0000-0000", Role.ADMIN));
        adminToken = TestAuth.login(mockMvc, email, "admin-password");
    }

    @Test
    void 후보는_중복을_빼고_3장을_돌려준다() throws Exception {
        given(pixabayClient.isEnabled()).willReturn(true);
        String keyword = "hair dryer " + UUID.randomUUID(); // 다른 테스트의 캐시와 섞이지 않게
        given(pixabayClient.search(keyword)).willReturn(List.of(
                image(1, "https://pixabay.com/get/a.jpg"),
                image(1, "https://pixabay.com/get/a.jpg"), // 같은 사진 → 한 번만
                image(2, "https://pixabay.com/get/b.jpg"),
                image(3, "https://pixabay.com/get/c.jpg"),
                image(4, "https://pixabay.com/get/d.jpg")));
        Product product = fixtures.productWithStock(10000, 5);

        mockMvc.perform(get("/api/admin/products/" + product.getId() + "/image-candidates")
                        .param("keyword", keyword)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].pixabayId").value(1))
                .andExpect(jsonPath("$[1].pixabayId").value(2))
                .andExpect(jsonPath("$[2].pixabayId").value(3))
                .andExpect(jsonPath("$[0].previewUrl").value("https://cdn.pixabay.com/preview/1.jpg"))
                .andExpect(jsonPath("$[0].pageUrl").value("https://pixabay.com/photos/1/"))
                .andExpect(jsonPath("$[0].author").value("photographer"))
                .andExpect(jsonPath("$[0].webformatUrl").doesNotExist()); // 내려받을 주소는 프론트에 주지 않는다

        // 같은 검색어를 다시 찾으면 캐시에서 꺼낸다 → Pixabay 는 한 번만 불린다
        mockMvc.perform(get("/api/admin/products/" + product.getId() + "/image-candidates")
                        .param("keyword", keyword)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(jsonPath("$.length()").value(3));
        verify(pixabayClient, times(1)).search(keyword);
    }

    @Test
    void 검색어가_없으면_상품_이름으로_찾고_결과가_없으면_빈_배열() throws Exception {
        given(pixabayClient.isEnabled()).willReturn(true);
        Product product = fixtures.productWithStock(10000, 5); // imageKeyword 가 없는 상품

        mockMvc.perform(get("/api/admin/products/" + product.getId() + "/image-candidates")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        verify(pixabayClient).search(product.getName());

        // 없는 상품 → 404
        mockMvc.perform(get("/api/admin/products/999999/image-candidates")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void pixabayId_로_저장하면_내_서버로_내려받고_예전_사진은_지운다() throws Exception {
        given(pixabayClient.isEnabled()).willReturn(true);
        Product product = fixtures.productWithStock(10000, 5);

        // 먼저 관리자가 직접 사진을 올려 둔다
        String uploaded = JsonPath.read(mockMvc.perform(multipart("/api/admin/products/" + product.getId() + "/image")
                        .file(new MockMultipartFile("file", "photo.png", "image/png", PNG))
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.imageUrl");

        given(pixabayClient.findById(777L)).willReturn(Optional.of(image(777, "https://pixabay.com/get/g777_640.jpg")));
        given(pixabayClient.download("https://pixabay.com/get/g777_640.jpg")).willReturn(Optional.of(JPG));

        String body = mockMvc.perform(post("/api/admin/products/" + product.getId() + "/image/pixabay")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pixabayId\":777}")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(product.getId()))
                .andReturn().getResponse().getContentAsString();

        String imageUrl = JsonPath.read(body, "$.imageUrl");
        assertThat(imageUrl).startsWith("/uploads/products/" + product.getId() + "-").endsWith(".jpg");
        assertThat(Files.readAllBytes(uploadedFile(imageUrl))).isEqualTo(JPG); // Pixabay 주소가 아니라 내 서버 파일
        assertThat(Files.exists(uploadedFile(uploaded))).isFalse();           // 예전 사진은 지워졌다
        assertThat(productRepository.findById(product.getId()).orElseThrow().getImageUrl()).isEqualTo(imageUrl);
    }

    @Test
    void Pixabay_가_아닌_주소는_내려받지_않는다() throws Exception {
        given(pixabayClient.isEnabled()).willReturn(true);
        Product product = fixtures.productWithStock(10000, 5);
        String url = "/api/admin/products/" + product.getId() + "/image/pixabay";

        List<String> badUrls = List.of(
                "http://169.254.169.254/latest/meta-data/", // 클라우드 서버 내부 정보 주소
                "http://pixabay.com/get/a.jpg",             // https 가 아님
                "https://pixabay.com.evil.example/a.jpg",   // 이름만 비슷한 다른 호스트
                "https://pixabay.com@evil.example/a.jpg",   // @ 뒤가 진짜 호스트
                "https://localhost:8080/a.jpg");
        long id = 900;
        for (String badUrl : badUrls) {
            id++;
            given(pixabayClient.findById(id)).willReturn(Optional.of(image(id, badUrl)));
            mockMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"pixabayId\":" + id + "}")
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isBadGateway())
                    .andExpect(jsonPath("$.code").value("IMAGE_DOWNLOAD_FAILED"));
        }
        verify(pixabayClient, never()).download(anyString()); // 한 번도 요청하지 않았다

        // Pixabay 에 없는 사진 id
        given(pixabayClient.findById(999L)).willReturn(Optional.empty());
        mockMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pixabayId\":999}")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadGateway());

        // 내려받은 파일이 이미지가 아님 → 502
        given(pixabayClient.findById(1000L)).willReturn(Optional.of(image(1000, "https://cdn.pixabay.com/x.jpg")));
        given(pixabayClient.download("https://cdn.pixabay.com/x.jpg")).willReturn(Optional.of("<html>".getBytes()));
        mockMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pixabayId\":1000}")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("IMAGE_DOWNLOAD_FAILED"));

        // pixabayId 를 안 보냄 → 400
        mockMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content("{}")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest());

        assertThat(productRepository.findById(product.getId()).orElseThrow().getImageUrl()).isNull();
    }

    @Test
    void 키가_없으면_503() throws Exception {
        given(pixabayClient.isEnabled()).willReturn(false);
        Product product = fixtures.productWithStock(10000, 5);

        mockMvc.perform(get("/api/admin/products/" + product.getId() + "/image-candidates")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("IMAGE_SEARCH_UNAVAILABLE"))
                .andExpect(jsonPath("$.message").value("사진 검색 기능이 설정되지 않았습니다."));
        mockMvc.perform(post("/api/admin/products/" + product.getId() + "/image/pixabay")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"pixabayId\":1}")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isServiceUnavailable());
        mockMvc.perform(post("/api/admin/products/images/auto-fill")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void 일반_회원은_403() throws Exception {
        Product product = fixtures.productWithStock(10000, 5);
        String userToken = signupAndLogin(mockMvc, "user-" + UUID.randomUUID() + "@example.com", "password123");

        mockMvc.perform(get("/api/admin/products/" + product.getId() + "/image-candidates")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/admin/products/" + product.getId() + "/image/pixabay")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"pixabayId\":1}")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/admin/products/images/auto-fill")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void 상품_등록_때_사진을_자동으로_넣고_실패해도_등록은_성공한다() throws Exception {
        given(pixabayClient.isEnabled()).willReturn(true);

        // 1) 검색 결과 1번째 사진이 자동으로 들어간다 (imageKeyword 로 검색)
        String keyword = "frying pan " + UUID.randomUUID();
        given(pixabayClient.search(keyword)).willReturn(List.of(
                image(11, "https://pixabay.com/get/pan1.png"), image(12, "https://pixabay.com/get/pan2.png")));
        given(pixabayClient.download("https://pixabay.com/get/pan1.png")).willReturn(Optional.of(PNG));

        mockMvc.perform(post("/api/admin/products").contentType(MediaType.APPLICATION_JSON)
                        .content(productBody("프라이팬", keyword))
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.imageKeyword").value(keyword))
                .andExpect(jsonPath("$.imageUrl").value(org.hamcrest.Matchers.startsWith("/uploads/products/")));

        // 2) 검색 결과 0개 → 사진 없이 등록
        mockMvc.perform(post("/api/admin/products").contentType(MediaType.APPLICATION_JSON)
                        .content(productBody("결과없음-" + UUID.randomUUID(), null))
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.imageUrl").doesNotExist());

        // 3) Pixabay 가 예상 못 한 에러를 내도 등록은 성공
        String broken = "broken " + UUID.randomUUID();
        given(pixabayClient.search(broken)).willThrow(new IllegalStateException("Pixabay 고장"));
        mockMvc.perform(post("/api/admin/products").contentType(MediaType.APPLICATION_JSON)
                        .content(productBody("고장", broken))
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.imageUrl").doesNotExist());

        // 4) 내려받기 실패 → 사진 없이 등록
        String noDownload = "no download " + UUID.randomUUID();
        given(pixabayClient.search(noDownload)).willReturn(List.of(image(13, "https://pixabay.com/get/x.jpg")));
        given(pixabayClient.download("https://pixabay.com/get/x.jpg")).willReturn(Optional.empty());
        mockMvc.perform(post("/api/admin/products").contentType(MediaType.APPLICATION_JSON)
                        .content(productBody("내려받기실패", noDownload))
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.imageUrl").doesNotExist());
    }

    @Test
    void 시작_시_자동_채움은_관리자가_올린_사진을_덮어쓰지_않는다() throws Exception {
        given(pixabayClient.isEnabled()).willReturn(true);
        given(pixabayClient.search(anyString())).willReturn(List.of(image(55, "https://cdn.pixabay.com/photo/55_640.png")));
        given(pixabayClient.download("https://cdn.pixabay.com/photo/55_640.png")).willReturn(Optional.of(PNG));

        Product withPhoto = fixtures.productWithStock(10000, 5);
        String adminPhoto = JsonPath.read(mockMvc.perform(multipart("/api/admin/products/" + withPhoto.getId() + "/image")
                        .file(new MockMultipartFile("file", "mine.jpg", "image/jpeg", JPG))
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.imageUrl");
        Product withoutPhoto = fixtures.productWithStock(10000, 5);

        // 서버 시작 때처럼 실행 (테스트 설정은 auto-fill-on-startup: false 라서 직접 켜서 만든다)
        new ProductImageBackfillRunner(productImageSearchService, true).run();

        assertThat(productRepository.findById(withPhoto.getId()).orElseThrow().getImageUrl()).isEqualTo(adminPhoto);
        assertThat(Files.readAllBytes(uploadedFile(adminPhoto))).isEqualTo(JPG); // 파일도 그대로
        assertThat(productRepository.findById(withoutPhoto.getId()).orElseThrow().getImageUrl())
                .startsWith("/uploads/products/" + withoutPhoto.getId() + "-");
        assertThat(productRepository.findAllByImageUrlIsNullOrderById()).isEmpty();

        // 다시 실행해도 채울 상품이 없다 (이미 사진이 있는 상품은 검색조차 하지 않는다)
        mockMvc.perform(post("/api/admin/products/images/auto-fill")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.filled").value(0))
                .andExpect(jsonPath("$.failed").value(0));
        verify(pixabayClient, never()).findById(anyLong());
    }

    private static PixabayImage image(long id, String webformatUrl) {
        return new PixabayImage(id, "https://cdn.pixabay.com/preview/" + id + ".jpg", webformatUrl,
                "https://pixabay.com/photos/" + id + "/", "photographer", "tag");
    }

    private String productBody(String name, String imageKeyword) {
        return "{\"categoryId\":" + fixtures.anyCategoryId() + ",\"name\":\"" + name + "\",\"description\":\"설명\","
                + "\"price\":10000,\"optionName\":null,\"imageUrl\":null,"
                + "\"imageKeyword\":" + (imageKeyword == null ? "null" : "\"" + imageKeyword + "\"") + "}";
    }

    private static Path uploadedFile(String imageUrl) {
        return Path.of("build/test-uploads", imageUrl.substring("/uploads/".length()));
    }
}
