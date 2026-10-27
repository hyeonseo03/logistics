package com.logistics.backend.global.init;

import com.logistics.backend.category.entity.Category;
import com.logistics.backend.category.repository.CategoryRepository;
import com.logistics.backend.inventory.entity.Inventory;
import com.logistics.backend.inventory.repository.InventoryRepository;
import com.logistics.backend.product.entity.Product;
import com.logistics.backend.product.repository.ProductRepository;
import com.logistics.backend.warehouse.entity.Warehouse;
import com.logistics.backend.warehouse.entity.WarehouseRegion;
import com.logistics.backend.warehouse.repository.WarehouseRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.logistics.backend.warehouse.entity.WarehouseRegion.BUSAN;
import static com.logistics.backend.warehouse.entity.WarehouseRegion.GYEONGGI;
import static com.logistics.backend.warehouse.entity.WarehouseRegion.SEOUL;

// 서버가 시작될 때 실행된다. 물류센터, 카테고리, 상품, 재고 샘플 데이터를 넣는다
//
// "이름으로 찾아보고 없으면 추가" 방식이라 서버를 다시 켜도 중복되지 않고,
// 예전에 만든 DB 에도 새로 생긴 카테고리·상품만 추가된다. (재고는 상품을 새로 만들 때만 같이 넣는다)
// 주의: 맨 앞 12개 상품의 순서는 바꾸지 않는다 (SampleOrderInitializer 가 products.get(2) = 콜드브루 처럼 순서에 의존)
@Slf4j
@Component
@Order(2) // 관리자 계정(AdminInitializer) 다음, 샘플 주문(SampleOrderInitializer) 전에 실행
@RequiredArgsConstructor
public class DataInitializer implements CommandLineRunner {

    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;
    private final WarehouseRepository warehouseRepository;
    private final InventoryRepository inventoryRepository;

    // 센터별 재고 한 줄: 어느 센터에, 현재재고, 예약재고 (판매가능재고 = 현재 - 예약, 10개 미만이면 품절 임박)
    private record Stock(WarehouseRegion region, int quantity, int reserved) {
    }

    // 상품 한 개의 샘플 데이터
    private record Seed(String category, String name, String description, int price, String optionName,
                        String imageKeyword, LocalDateTime createdAt, List<Stock> stocks) {
    }

    private static final List<String> CATEGORIES = List.of(
            "식품", "생활용품", "전자기기", "패션", // 처음부터 있던 4개 (순서 유지)
            "신선식품", "주방용품", "뷰티", "가전", "스포츠·레저", "반려동물", "문구·오피스"
    );

    // 실제 브랜드 이름은 쓰지 않는다 (상표 문제). imageKeyword 는 Pixabay 사진 검색어 (영어)
    private static final List<Seed> PRODUCTS = List.of(
            // ───── 처음부터 있던 12개 (프론트 mocks 와 같은 데이터, 순서 유지) ─────
            seed("식품", "제주 감귤 3kg", "새콤달콤한 제주산 햇감귤입니다.", 19900, null, "tangerines", day(8, 5),
                    new Stock(BUSAN, 120, 5)),                                    // 부산에만 있음
            seed("식품", "유기농 현미 10kg", "국내산 유기농 현미입니다.", 38000, null, "brown rice", day(8, 8),
                    new Stock(GYEONGGI, 50, 3), new Stock(BUSAN, 30, 0)),
            seed("식품", "콜드브루 원액 1L", "물이나 우유에 타서 마시는 커피 원액입니다.", 15900, null, "cold brew coffee", day(8, 20),
                    new Stock(SEOUL, 40, 4)),
            seed("식품", "무항생제 달걀 30구", "무항생제 인증을 받은 신선한 달걀입니다.", 12900, null, "eggs", day(9, 10),
                    new Stock(SEOUL, 0, 0), new Stock(GYEONGGI, 25, 2)),           // 서울 품절, 경기에만 있음
            seed("생활용품", "3겹 롤화장지 30롤", "부드럽고 도톰한 3겹 화장지입니다.", 21900, null, "toilet paper", day(8, 2),
                    new Stock(GYEONGGI, 200, 10), new Stock(BUSAN, 80, 0)),
            seed("생활용품", "대용량 세탁세제 3L", "드럼·일반 세탁기 겸용 액체 세제입니다.", 17500, null, "laundry detergent", day(8, 15),
                    new Stock(GYEONGGI, 4, 4)),                                   // 모두 예약됨 → 품절
            seed("생활용품", "스테인리스 텀블러 500ml", "보온·보냉이 되는 텀블러입니다.", 24000, "실버", "tumbler", day(9, 1),
                    new Stock(SEOUL, 15, 2), new Stock(BUSAN, 10, 0)),
            seed("전자기기", "무선 이어폰", "노이즈 캔슬링을 지원하는 블루투스 이어폰입니다.", 89000, "블랙", "wireless earbuds", day(8, 25),
                    new Stock(SEOUL, 8, 2)),                                      // 품절 임박
            seed("전자기기", "고속 충전기 65W", "노트북과 휴대폰을 함께 충전할 수 있습니다.", 39000, null, "phone charger", day(9, 5),
                    new Stock(SEOUL, 0, 0)),                                      // 품절
            seed("전자기기", "블루투스 키보드", "기기 3대까지 연결되는 무선 키보드입니다.", 54000, "화이트 / 한글 자판", "keyboard", day(9, 12),
                    new Stock(GYEONGGI, 12, 9)),                                  // 품절 임박
            seed("패션", "기본 반팔 티셔츠", "매일 입기 좋은 면 100% 티셔츠입니다.", 15000, "화이트 / L", "white t-shirt", day(8, 12),
                    new Stock(BUSAN, 70, 0)),
            seed("패션", "경량 패딩 조끼", "가볍고 따뜻한 간절기용 패딩 조끼입니다.", 49000, "그레이 / FREE", "puffer vest", day(9, 18),
                    new Stock(SEOUL, 5, 5), new Stock(GYEONGGI, 9, 1)),            // 품절 임박

            // ───── 식품 ─────
            seed("식품", "매운 라면 5입", "얼큰하고 매콤한 국물 라면 5개 묶음입니다.", 4980, null, "ramen noodles", day(9, 20),
                    new Stock(SEOUL, 300, 12), new Stock(BUSAN, 150, 0)),
            seed("식품", "즉석밥 12개", "전자레인지 2분이면 완성되는 즉석밥 210g 12개입니다.", 13900, null, "cooked rice bowl", day(9, 22),
                    new Stock(GYEONGGI, 180, 6)),
            seed("식품", "견과류 믹스 30봉", "아몬드·호두·캐슈넛을 하루 한 봉씩 먹기 좋게 담았습니다.", 22900, null, "mixed nuts", day(9, 25),
                    new Stock(SEOUL, 7, 1)),                                      // 품절 임박

            // ───── 신선식품 ─────
            seed("신선식품", "국내산 사과 3kg", "아삭하고 달콤한 국내산 사과 10~13과입니다.", 27900, null, "red apples", day(10, 1),
                    new Stock(GYEONGGI, 40, 3), new Stock(BUSAN, 25, 0)),
            seed("신선식품", "한돈 삼겹살 500g", "구이용으로 두툼하게 썬 국내산 돼지고기 삼겹살입니다. (냉장)", 16900, "구이용", "pork belly", day(10, 2),
                    new Stock(SEOUL, 30, 4)),
            seed("신선식품", "친환경 방울토마토 1kg", "무농약 인증을 받은 새콤달콤한 방울토마토입니다.", 11900, null, "cherry tomatoes", day(10, 3),
                    new Stock(GYEONGGI, 8, 2)),                                   // 품절 임박
            seed("신선식품", "냉동 새우 1kg", "손질된 흰다리 새우를 급속 냉동했습니다.", 24900, "대 (31~40미)", "shrimp", day(10, 4),
                    new Stock(SEOUL, 0, 0)),                                      // 품절

            // ───── 생활용품 ─────
            seed("생활용품", "물티슈 100매 10팩", "도톰한 엠보싱 원단의 순한 물티슈입니다.", 15900, "캡형", "wet wipes", day(9, 21),
                    new Stock(GYEONGGI, 220, 8), new Stock(BUSAN, 90, 0)),
            seed("생활용품", "섬유유연제 2L", "은은한 향이 오래가는 고농축 섬유유연제입니다.", 9900, "코튼 향", "laundry", day(9, 27),
                    new Stock(SEOUL, 60, 2)),

            // ───── 주방용품 ─────
            seed("주방용품", "논스틱 프라이팬 28cm", "기름을 적게 써도 눌어붙지 않는 코팅 프라이팬입니다. 인덕션 겸용.", 32000, null, "frying pan", day(9, 23),
                    new Stock(GYEONGGI, 45, 1)),
            seed("주방용품", "스테인리스 냄비 세트", "16·20·24cm 냄비 3종 세트입니다. 통삼중 바닥으로 열이 고르게 전해집니다.", 69000, "3종", "cooking pot", day(9, 26),
                    new Stock(SEOUL, 6, 0)),                                      // 품절 임박
            seed("주방용품", "실리콘 조리도구 5종", "뒤집개·국자·주걱·집게·거품기 5종 세트입니다. 내열 230도.", 18900, "그레이", "kitchen utensils", day(10, 5),
                    new Stock(GYEONGGI, 70, 0), new Stock(BUSAN, 30, 0)),
            seed("주방용품", "밀폐용기 10종", "전자레인지·식기세척기에 쓸 수 있는 유리 밀폐용기 세트입니다.", 39900, null, "food container", day(10, 6),
                    new Stock(SEOUL, 35, 3)),

            // ───── 뷰티 ─────
            seed("뷰티", "수분 크림 50ml", "건조한 피부에 촉촉함을 채워 주는 저자극 수분 크림입니다.", 28000, null, "face cream", day(9, 24),
                    new Stock(SEOUL, 50, 4)),
            seed("뷰티", "선크림 SPF50", "끈적임 없이 가볍게 발리는 데일리 선크림 50ml 입니다.", 19800, null, "sunscreen", day(9, 28),
                    new Stock(SEOUL, 9, 3), new Stock(BUSAN, 3, 0)),               // 품절 임박
            seed("뷰티", "약산성 샴푸 500ml", "두피 자극을 줄인 약산성 샴푸입니다.", 14900, null, "shampoo bottle", day(10, 7),
                    new Stock(GYEONGGI, 120, 5)),
            seed("뷰티", "핸드크림 3종", "시어버터가 들어간 핸드크림 50ml 3개 세트입니다.", 12000, "무향 / 라벤더 / 시트러스", "hand cream", day(10, 8),
                    new Stock(SEOUL, 80, 0)),

            // ───── 가전 ─────
            seed("가전", "헤어드라이기", "1800W 강한 바람과 음이온 기능을 갖춘 접이식 드라이기입니다.", 45000, "화이트", "hair dryer", day(9, 29),
                    new Stock(SEOUL, 25, 2), new Stock(GYEONGGI, 15, 0)),
            seed("가전", "무선 청소기", "최대 40분 사용하는 가벼운 무선 스틱 청소기입니다.", 189000, null, "vacuum cleaner", day(10, 9),
                    new Stock(GYEONGGI, 12, 4)),                                  // 품절 임박
            seed("가전", "전기포트 1.7L", "스테인리스 내부, 자동 전원 차단 기능이 있는 전기포트입니다.", 29900, null, "electric kettle", day(10, 10),
                    new Stock(SEOUL, 40, 1)),
            seed("가전", "에어프라이어 5L", "기름 없이 바삭하게 조리하는 5L 대용량 에어프라이어입니다.", 79000, null, "air fryer", day(10, 11),
                    new Stock(GYEONGGI, 6, 6)),                                   // 모두 예약됨 → 품절

            // ───── 전자기기 ─────
            seed("전자기기", "보조배터리 10000mAh", "고속 충전을 지원하는 작고 가벼운 보조배터리입니다.", 25900, "블랙", "power bank", day(9, 30),
                    new Stock(SEOUL, 90, 7), new Stock(BUSAN, 40, 0)),
            seed("전자기기", "무선 마우스", "소리가 거의 나지 않는 저소음 무선 마우스입니다.", 19900, "그레이", "computer mouse", day(10, 12),
                    new Stock(GYEONGGI, 65, 2)),

            // ───── 패션 ─────
            seed("패션", "데님 청바지", "신축성이 좋은 스트레이트핏 청바지입니다.", 39000, "중청 / 30", "jeans", day(10, 13),
                    new Stock(BUSAN, 45, 1)),
            seed("패션", "러닝화", "쿠션이 좋은 가벼운 러닝화입니다.", 79000, "블랙 / 270", "running shoes", day(10, 14),
                    new Stock(SEOUL, 20, 3), new Stock(GYEONGGI, 4, 0)),

            // ───── 스포츠·레저 ─────
            seed("스포츠·레저", "요가 매트", "미끄럼 방지 TPE 소재의 10mm 두께 요가 매트입니다.", 24900, "퍼플", "yoga mat", day(10, 15),
                    new Stock(GYEONGGI, 55, 0)),
            seed("스포츠·레저", "아령 2kg 세트", "손에 잘 잡히는 코팅 아령 2kg 2개 세트입니다.", 15900, null, "dumbbell", day(10, 16),
                    new Stock(SEOUL, 30, 2)),
            seed("스포츠·레저", "캠핑 의자", "접어서 가방에 넣는 경량 캠핑 의자입니다. 최대 하중 120kg.", 34900, "카키", "camping chair", day(10, 17),
                    new Stock(BUSAN, 5, 1)),                                      // 품절 임박
            seed("스포츠·레저", "스포츠 물병 1L", "눈금이 있는 BPA 프리 트라이탄 물병입니다.", 12900, "블루", "water bottle sport", day(10, 18),
                    new Stock(SEOUL, 100, 4), new Stock(GYEONGGI, 50, 0)),

            // ───── 반려동물 ─────
            seed("반려동물", "강아지 사료 2kg", "소화가 잘되는 전 연령 강아지용 사료입니다.", 21900, "연어", "dog food", day(10, 19),
                    new Stock(GYEONGGI, 60, 3)),
            seed("반려동물", "고양이 모래 5L", "먼지가 적고 잘 뭉치는 벤토나이트 모래입니다.", 9900, "무향", "cat litter", day(10, 20),
                    new Stock(SEOUL, 80, 5), new Stock(BUSAN, 40, 0)),
            seed("반려동물", "고양이 장난감 세트", "낚싯대·공·쥐 인형 등 5종 장난감 세트입니다.", 11900, null, "cat toy", day(10, 21),
                    new Stock(SEOUL, 8, 0)),                                      // 품절 임박
            seed("반려동물", "반려견 리드줄", "손잡이가 푹신한 1.5m 반려견 리드줄입니다.", 13900, "M / 네이비", "dog leash", day(10, 22),
                    new Stock(GYEONGGI, 35, 1)),

            // ───── 문구·오피스 ─────
            seed("문구·오피스", "A4 복사용지 500매", "잉크 번짐이 적은 80g A4 복사용지입니다.", 6900, null, "copy paper", day(10, 1),
                    new Stock(GYEONGGI, 400, 20), new Stock(BUSAN, 150, 0)),
            seed("문구·오피스", "젤펜 10색", "부드럽게 써지는 0.5mm 젤펜 10색 세트입니다.", 8900, null, "gel pens", day(10, 4),
                    new Stock(SEOUL, 75, 0)),
            seed("문구·오피스", "스프링 노트 5권", "B5 크기 80매 줄노트 5권 묶음입니다.", 9500, null, "notebook", day(10, 8),
                    new Stock(SEOUL, 120, 6)),
            seed("문구·오피스", "데스크 정리함", "펜·메모지·스마트폰을 한 곳에 두는 원목 책상 정리함입니다.", 23900, "내추럴", "desk organizer", day(10, 12),
                    new Stock(GYEONGGI, 18, 2))
    );

    @Override
    @Transactional
    public void run(String... args) {
        Map<WarehouseRegion, Warehouse> warehouses = initWarehouses();
        Map<String, Category> categories = initCategories();

        int created = 0;
        for (Seed seed : PRODUCTS) {
            if (addProductIfMissing(seed, categories, warehouses)) {
                created++;
            }
        }
        if (created > 0) {
            log.info("샘플 상품 {}개를 추가했습니다.", created);
        }
    }

    private Map<WarehouseRegion, Warehouse> initWarehouses() {
        if (warehouseRepository.count() == 0) {
            warehouseRepository.saveAll(List.of(
                    new Warehouse("서울 물류센터", SEOUL, "서울시 송파구 문정로 10", true),
                    new Warehouse("경기 물류센터", GYEONGGI, "경기도 이천시 마장면 물류로 20", true),
                    new Warehouse("부산 물류센터", BUSAN, "부산시 강서구 신항로 30", false)
            ));
        }

        // 지역 → 센터 (같은 지역 센터가 여러 곳이면 먼저 만든 곳)
        Map<WarehouseRegion, Warehouse> byRegion = new EnumMap<>(WarehouseRegion.class);
        for (Warehouse warehouse : warehouseRepository.findAll(Sort.by("id"))) {
            byRegion.putIfAbsent(warehouse.getRegion(), warehouse);
        }
        return byRegion;
    }

    // 이름으로 찾아보고 없으면 만든다
    private Map<String, Category> initCategories() {
        Map<String, Category> byName = new HashMap<>();
        for (String name : CATEGORIES) {
            Category category = categoryRepository.findFirstByName(name)
                    .orElseGet(() -> categoryRepository.save(new Category(name)));
            byName.put(name, category);
        }
        return byName;
    }

    // 같은 이름의 상품이 있으면 사진 검색어만 (비어 있을 때) 채우고, 없으면 상품과 재고를 새로 만든다
    private boolean addProductIfMissing(Seed seed, Map<String, Category> categories, Map<WarehouseRegion, Warehouse> warehouses) {
        Optional<Product> existing = productRepository.findFirstByName(seed.name());
        if (existing.isPresent()) {
            existing.get().fillImageKeywordIfEmpty(seed.imageKeyword()); // 트랜잭션이 끝날 때 자동으로 UPDATE 된다
            return false;
        }

        Product product = productRepository.save(new Product(categories.get(seed.category()), seed.name(),
                seed.description(), seed.price(), seed.optionName(), null, seed.imageKeyword(), seed.createdAt()));
        for (Stock stock : seed.stocks()) {
            Warehouse warehouse = warehouses.get(stock.region());
            if (warehouse != null) {
                inventoryRepository.save(new Inventory(product, warehouse, stock.quantity(), stock.reserved()));
            }
        }
        return true;
    }

    private static Seed seed(String category, String name, String description, int price, String optionName,
                             String imageKeyword, LocalDateTime createdAt, Stock... stocks) {
        return new Seed(category, name, description, price, optionName, imageKeyword, createdAt, List.of(stocks));
    }

    // 2026년 month 월 dayOfMonth 일 오전 9시 (상품 등록일)
    private static LocalDateTime day(int month, int dayOfMonth) {
        return LocalDateTime.of(2026, month, dayOfMonth, 9, 0);
    }
}
