package com.logistics.backend.forecast;

import com.logistics.backend.TestAuth;
import com.logistics.backend.TestFixtures;
import com.logistics.backend.forecast.entity.DemandForecast;
import com.logistics.backend.forecast.repository.DemandForecastRepository;
import com.logistics.backend.product.entity.Product;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.logistics.backend.TestAuth.signupAndLogin;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// AI 수요 예측 API: 예측 행(Python 대신 직접 넣음) + 재고 → 품절 예상일 · 보충 추천 · 상태 계산 확인
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestFixtures.class)
class ForecastFlowTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private TestFixtures fixtures;
    @Autowired private DemandForecastRepository forecastRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private String adminToken;

    @BeforeEach
    void setUp() throws Exception {
        forecastRepository.deleteAll(); // 테스트마다 예측 테이블을 비우고 시작
        String email = "admin-" + UUID.randomUUID() + "@example.com";
        userRepository.save(new User(email, passwordEncoder.encode("admin-password"), "관리자", "010-0000-0000", Role.ADMIN));
        adminToken = TestAuth.login(mockMvc, email, "admin-password");
    }

    @Test
    void 예측이_없으면_빈_목록() throws Exception {
        mockMvc.perform(get("/api/admin/forecasts").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.baseDate").value(nullValue()))
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void 품절_예상일_보충_추천_상태_계산() throws Exception {
        LocalDate base = LocalDate.now();
        // 재고 10, 하루 2개 → 누적 12 가 되는 6번째 날(기준일+5) 품절 → DANGER, 보충 28-10=18
        Product danger = productWithForecast(10, 2.0, base);
        // 재고 20, 하루 2개 → 누적 22 가 되는 11번째 날(기준일+10) 품절 → WARNING, 보충 8
        Product warning = productWithForecast(20, 2.0, base);
        // 재고 5, 하루 0.4개 → 누적 5.2 가 되는 13번째 날(기준일+12) → WARNING, 보충 ceil(5.6-5)=1
        Product warningLater = productWithForecast(5, 0.4, base);
        // 재고 100, 하루 1.5개 → 14일 21개, 품절 안 됨 → SAFE, 보충 0
        Product safe = productWithForecast(100, 1.5, base);
        // 예전 기준일 예측은 무시되어야 한다 (가장 최근 base_date 만 사용)
        saveForecast(safe, base.minusDays(1), 999.0);

        mockMvc.perform(get("/api/admin/forecasts").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.baseDate").value(base.toString()))
                .andExpect(jsonPath("$.modelName").value("dlinear+attention"))
                .andExpect(jsonPath("$.items.length()").value(4))
                // 정렬: 위험 → 주의(품절 예상일 빠른 순) → 여유
                .andExpect(jsonPath("$.items[0].productId").value(danger.getId()))
                .andExpect(jsonPath("$.items[0].status").value("DANGER"))
                .andExpect(jsonPath("$.items[0].availableStock").value(10))
                .andExpect(jsonPath("$.items[0].forecast7Days").value(14.0))
                .andExpect(jsonPath("$.items[0].forecast14Days").value(28.0))
                .andExpect(jsonPath("$.items[0].stockoutDate").value(base.plusDays(5).toString()))
                .andExpect(jsonPath("$.items[0].daysUntilStockout").value(5))
                .andExpect(jsonPath("$.items[0].reorderQuantity").value(18))
                .andExpect(jsonPath("$.items[1].productId").value(warning.getId()))
                .andExpect(jsonPath("$.items[1].status").value("WARNING"))
                .andExpect(jsonPath("$.items[1].daysUntilStockout").value(10))
                .andExpect(jsonPath("$.items[1].reorderQuantity").value(8))
                .andExpect(jsonPath("$.items[2].productId").value(warningLater.getId()))
                .andExpect(jsonPath("$.items[2].status").value("WARNING"))
                .andExpect(jsonPath("$.items[2].stockoutDate").value(base.plusDays(12).toString()))
                .andExpect(jsonPath("$.items[2].reorderQuantity").value(1))
                .andExpect(jsonPath("$.items[3].productId").value(safe.getId()))
                .andExpect(jsonPath("$.items[3].status").value("SAFE"))
                .andExpect(jsonPath("$.items[3].stockoutDate").value(nullValue()))
                .andExpect(jsonPath("$.items[3].daysUntilStockout").value(nullValue()))
                .andExpect(jsonPath("$.items[3].forecast14Days").value(21.0))
                .andExpect(jsonPath("$.items[3].reorderQuantity").value(0));
    }

    @Test
    void 상세는_14일_예측과_최근_28일_판매() throws Exception {
        // 기준일을 내일로: 최근 28일 = 오늘까지 → 오늘 주문이 그래프에 들어간다
        LocalDate base = LocalDate.now().plusDays(1);
        Product product = productWithForecast(10, 2.0, base);

        String token = signupAndLogin(mockMvc, "forecast-" + UUID.randomUUID() + "@example.com", "password123");
        mockMvc.perform(post("/api/cart/items").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + product.getId() + ",\"quantity\":3}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/orders").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(TestFixtures.ORDER_BODY))
                .andExpect(status().isCreated());

        // 주문 3개가 예약돼서 판매 가능 재고 7 → 누적 8 이 되는 4번째 날(기준일+3) 품절
        mockMvc.perform(get("/api/admin/forecasts/" + product.getId()).header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productId").value(product.getId()))
                .andExpect(jsonPath("$.availableStock").value(7))
                .andExpect(jsonPath("$.daysUntilStockout").value(3))
                .andExpect(jsonPath("$.status").value("DANGER"))
                .andExpect(jsonPath("$.daily.length()").value(14))
                .andExpect(jsonPath("$.daily[0].date").value(base.toString()))
                .andExpect(jsonPath("$.daily[0].predictedQuantity").value(2.0))
                .andExpect(jsonPath("$.recentSales.length()").value(28))
                .andExpect(jsonPath("$.recentSales[0].date").value(base.minusDays(28).toString()))
                .andExpect(jsonPath("$.recentSales[0].quantity").value(0))
                .andExpect(jsonPath("$.recentSales[27].date").value(LocalDate.now().toString()))
                .andExpect(jsonPath("$.recentSales[27].quantity").value(3));

        // 없는 상품 → 404
        mockMvc.perform(get("/api/admin/forecasts/999999").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_NOT_FOUND"));
    }

    @Test
    void 관리자가_아니면_403() throws Exception {
        String token = signupAndLogin(mockMvc, "user-" + UUID.randomUUID() + "@example.com", "password123");
        mockMvc.perform(get("/api/admin/forecasts").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mockMvc.perform(post("/api/admin/forecasts/run").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    // 서울 물류센터에 stock 개 있는 새 상품 + 기준일부터 14일 동안 매일 daily 개 예측
    private Product productWithForecast(int stock, double daily, LocalDate base) {
        Product product = fixtures.productWithStock(10000, stock);
        saveForecast(product, base, daily);
        return product;
    }

    private void saveForecast(Product product, LocalDate base, double daily) {
        List<DemandForecast> rows = new ArrayList<>();
        for (int i = 0; i < 14; i++) {
            rows.add(new DemandForecast(product, base, base.plusDays(i), daily, "dlinear+attention", LocalDateTime.now()));
        }
        forecastRepository.saveAll(rows);
    }
}
