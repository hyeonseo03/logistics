package com.logistics.backend.product;

import com.jayway.jsonpath.JsonPath;
import com.logistics.backend.TestFixtures;
import com.logistics.backend.product.entity.Product;
import com.logistics.backend.product.image.PixabayImage;
import com.logistics.backend.product.repository.ProductRepository;
import com.logistics.backend.product.service.ProductImageSearchServiceTestAccess;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static com.logistics.backend.TestAuth.signupAndLogin;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 할인가 · 홈 화면 섹션 · 지금 많이 팔리는 상품 · Pixabay 사진 고르기
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestFixtures.class)
class ProductHomeTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private TestFixtures fixtures;
    @Autowired private ProductRepository productRepository;

    @Test
    void 할인_상품은_할인가로_담기고_주문된다() throws Exception {
        Product product = discounted(fixtures.productWithStock(19900, 50), 20); // 19,900원 20% → 15,920원

        mockMvc.perform(get("/api/products/" + product.getId()))
                .andExpect(jsonPath("$.price").value(19900))
                .andExpect(jsonPath("$.discountRate").value(20))
                .andExpect(jsonPath("$.salePrice").value(15920));

        String token = signupAndLogin(mockMvc, "sale-" + UUID.randomUUID() + "@example.com", "password123");
        mockMvc.perform(post("/api/cart/items").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + product.getId() + ",\"quantity\":2}"))
                .andExpect(jsonPath("$.productTotal").value(15920 * 2));

        mockMvc.perform(post("/api/orders").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(TestFixtures.ORDER_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.items[0].price").value(15920));
    }

    @Test
    void 홈_화면은_특가_베스트_세일_신상품을_준다() throws Exception {
        Product deal = discounted(fixtures.productWithStock(10000, 30), 80); // 할인율 80% → 특가 맨 앞
        Product best = fixtures.productWithStock(10000, 500);

        // best 상품을 99개 주문 → 지금 많이 팔리는 상품 1위 (다른 테스트 주문은 몇 개씩이라 넘지 못한다)
        String token = signupAndLogin(mockMvc, "best-" + UUID.randomUUID() + "@example.com", "password123");
        mockMvc.perform(post("/api/cart/items").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"productId\":" + best.getId() + ",\"quantity\":99}")); // 장바구니 최대 수량
        mockMvc.perform(post("/api/orders").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(TestFixtures.ORDER_BODY))
                .andExpect(status().isCreated());

        String body = mockMvc.perform(get("/api/products/home"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deals[0].id").value(deal.getId()))
                .andExpect(jsonPath("$.best[0].id").value(best.getId()))
                .andExpect(jsonPath("$.sale").isArray())
                .andExpect(jsonPath("$.newest").isArray())
                .andReturn().getResponse().getContentAsString();

        // 특가에 나온 상품은 세일 목록에 또 나오지 않는다
        List<Integer> dealIds = JsonPath.read(body, "$.deals[*].id");
        List<Integer> saleIds = JsonPath.read(body, "$.sale[*].id");
        assertThat(saleIds).doesNotContainAnyElementsOf(dealIds);

        mockMvc.perform(get("/api/products/best?limit=1"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(best.getId()));
    }

    @Test
    void 사진은_검색어_첫_단어가_태그에_있는_것부터() {
        PixabayImage dog = image(1, "dog, puppy, pet");
        PixabayImage kibble = image(2, "dog food, kibble, bowl");
        List<PixabayImage> ranked = ProductImageSearchServiceTestAccess.rank(List.of(dog, kibble), "kibble dog food");
        assertThat(ranked).extracting(PixabayImage::id).containsExactly(2L, 1L);
    }

    private Product discounted(Product product, int rate) {
        product.changeDiscountRate(rate);
        return productRepository.save(product);
    }

    private static PixabayImage image(long id, String tags) {
        return new PixabayImage(id, "https://cdn.pixabay.com/p.jpg", "https://cdn.pixabay.com/w.jpg",
                "https://pixabay.com/p", "user", tags);
    }
}
