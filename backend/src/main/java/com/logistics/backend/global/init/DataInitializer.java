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

import static com.logistics.backend.warehouse.entity.WarehouseRegion.BUSAN;
import static com.logistics.backend.warehouse.entity.WarehouseRegion.GYEONGGI;
import static com.logistics.backend.warehouse.entity.WarehouseRegion.SEOUL;

// 서버가 시작될 때 실행된다. 물류센터, 카테고리, 상품, 재고 샘플 데이터를 넣는다
//
// "이름으로 찾아보고 없으면 추가" 방식이라 서버를 다시 켜도 중복되지 않는다. (재고는 상품을 새로 만들 때만 같이 넣는다)
//
// imageKeyword = Pixabay 사진 검색어 (영어). **첫 단어는 사진에 꼭 보여야 하는 물건**으로 쓴다.
//   예) 강아지 사료 → "kibble dog food" : "dog food" 로만 찾으면 사료보다 강아지 사진이 먼저 나온다.
//   ProductImageSearchService 가 태그에 첫 단어(kibble)가 있는 사진을 먼저 고른다
//
// 샘플 주문(SampleOrderInitializer)과 테스트가 이름으로 찾는 상품:
//   제주 감귤 3kg, 유기농 현미 10kg, 콜드브루 원액 1L, 3겹 롤화장지 30롤, 스테인리스 텀블러 500ml, 기본 반팔 티셔츠, 고속 충전기 65W(품절)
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

    // 상품 한 개의 샘플 데이터 (discountRate: 할인율 %, 30% 이상이면 홈 "오늘의 특가" 후보)
    private record Seed(String category, String name, String description, int price, int discountRate,
                        String imageKeyword, LocalDateTime createdAt, List<Stock> stocks) {
    }

    // 카테고리 (화면에 이 순서대로 나온다)
    private static final List<String> CATEGORIES = List.of(
            "홀리데이 마켓", "프리미엄 셀렉션", "채소", "과일·견과·쌀", "수산·해산·건어물", "정육·가공육·달걀",
            "국·반찬·메인요리", "간편식·밀키트·샐러드", "면·양념·오일", "생수·음료", "커피·차", "간식·과자·떡",
            "베이커리", "유제품", "와인·위스키·데낄라", "전통주", "패션의류", "패션잡화", "레저·홈언더웨어",
            "키즈웨어", "주방용품", "생활용품·리빙", "가전제품", "가구·인테리어", "유아동", "반려동물",
            "스포츠·레져·캠핑", "스킨케어·메이크업", "헤어·바디·구강", "럭셔리뷰티", "상품권"
    );

    // 실제 브랜드 이름은 쓰지 않는다 (상표 문제)
    private static final List<Seed> PRODUCTS = List.of(
            // ───── 홀리데이 마켓 ─────
            seed("홀리데이 마켓", "크리스마스 솔방울 리스 40cm", "현관과 거실을 꾸미는 솔방울 리스입니다.", 32900, 20, "wreath christmas", day(11, 20),
                    s(GYEONGGI, 60)),
            seed("홀리데이 마켓", "홀리데이 버터쿠키 선물세트", "버터 쿠키 4종을 담은 선물 상자입니다.", 24900, 15, "cookies christmas gift", day(11, 22),
                    s(SEOUL, 80)),
            seed("홀리데이 마켓", "LED 전구 가랜드 10m", "따뜻한 빛으로 공간을 꾸미는 장식용 전구입니다.", 15900, 35, "lights fairy garland", day(11, 18),
                    s(GYEONGGI, 120), s(BUSAN, 40)),
            // ───── 프리미엄 셀렉션 ─────
            seed("프리미엄 셀렉션", "1++ 한우 등심 선물세트 600g", "마블링이 고른 최상급 한우 등심입니다.", 129000, 10, "steak beef raw", day(11, 10),
                    s(SEOUL, 20), s(GYEONGGI, 15)),
            seed("프리미엄 셀렉션", "아카시아 꿀 선물세트 3병", "국내산 아카시아 꿀 3병을 담았습니다.", 45000, 0, "honey jar", day(10, 28),
                    s(GYEONGGI, 40)),
            seed("프리미엄 셀렉션", "마카롱 12구 선물세트", "6가지 맛 수제 마카롱 12개입입니다.", 28000, 25, "macarons colorful", day(11, 15),
                    s(SEOUL, 30)),
            // ───── 채소 ─────
            seed("채소", "친환경 방울토마토 1kg", "껍질이 얇고 달콤한 친환경 방울토마토입니다.", 9900, 0, "tomatoes cherry", day(10, 1),
                    s(SEOUL, 40), s(GYEONGGI, 40)),
            seed("채소", "유기농 브로콜리 2입", "단단하고 싱싱한 유기농 브로콜리입니다.", 5900, 0, "broccoli", day(10, 5),
                    s(GYEONGGI, 60), s(BUSAN, 30)),
            seed("채소", "국내산 양파 3kg", "볶음·찌개에 두루 쓰는 햇양파입니다.", 7900, 20, "onions", day(10, 8),
                    s(GYEONGGI, 100), s(BUSAN, 80)),
            // ───── 과일·견과·쌀 ─────
            seed("과일·견과·쌀", "제주 감귤 3kg", "새콤달콤한 제주산 햇감귤입니다.", 19900, 0, "tangerines", day(8, 5),
                    new Stock(BUSAN, 120, 5)),                                    // 부산에만 있음 (판매가능 115)
            seed("과일·견과·쌀", "유기농 현미 10kg", "국내산 유기농 현미입니다.", 38000, 0, "rice brown grain", day(8, 8),
                    new Stock(GYEONGGI, 50, 3), s(BUSAN, 30)),
            seed("과일·견과·쌀", "하루견과 30봉", "아몬드·호두·캐슈너트를 하루 한 봉씩 담았습니다.", 21900, 30, "nuts mixed", day(10, 12),
                    s(SEOUL, 70), s(GYEONGGI, 50)),
            // ───── 수산·해산·건어물 ─────
            seed("수산·해산·건어물", "냉동 손질 새우 1kg", "껍질과 내장을 손질한 대하 새우입니다.", 24900, 15, "shrimp", day(9, 20),
                    s(SEOUL, 30), s(BUSAN, 40)),
            seed("수산·해산·건어물", "노르웨이 생연어 500g", "회·스테이크용 생연어 필렛입니다.", 27900, 0, "salmon fillet", day(10, 15),
                    s(SEOUL, 25)),
            seed("수산·해산·건어물", "국산 마른 멸치 500g", "국물·볶음용 국산 멸치입니다.", 18900, 10, "anchovies dried", day(9, 25),
                    s(BUSAN, 60)),
            // ───── 정육·가공육·달걀 ─────
            seed("정육·가공육·달걀", "무항생제 달걀 30구", "무항생제 인증을 받은 신선한 달걀입니다.", 12900, 0, "eggs", day(9, 10),
                    s(SEOUL, 0), new Stock(GYEONGGI, 25, 2)),                     // 서울 품절, 경기에만 있음
            seed("정육·가공육·달걀", "한돈 삼겹살 구이용 600g", "두툼하게 썬 국내산 삼겹살입니다.", 16900, 20, "pork belly", day(10, 20),
                    s(SEOUL, 40), s(GYEONGGI, 40)),
            seed("정육·가공육·달걀", "훈제 베이컨 300g", "참나무로 훈연한 베이컨입니다.", 8900, 0, "bacon", day(10, 3),
                    s(GYEONGGI, 50)),
            // ───── 국·반찬·메인요리 ─────
            seed("국·반찬·메인요리", "진한 사골곰탕 500g 3팩", "오래 끓여 진한 사골 국물입니다.", 13900, 25, "soup bowl beef", day(10, 25),
                    s(GYEONGGI, 60)),
            seed("국·반찬·메인요리", "국산 배추김치 2kg", "국산 배추와 고춧가루로 담근 김치입니다.", 19900, 10, "kimchi", day(9, 15),
                    s(GYEONGGI, 50), s(BUSAN, 40)),
            seed("국·반찬·메인요리", "양념 소불고기 700g", "달콤짭짤한 양념에 재운 소불고기입니다.", 17900, 30, "beef stir fry", day(11, 2),
                    s(SEOUL, 30)),
            // ───── 간편식·밀키트·샐러드 ─────
            seed("간편식·밀키트·샐러드", "리코타 치즈 샐러드", "신선한 채소와 리코타 치즈 샐러드 1인분입니다.", 6900, 0, "salad bowl", day(11, 5),
                    s(SEOUL, 40)),
            seed("간편식·밀키트·샐러드", "밀푀유나베 밀키트 2인분", "재료와 육수를 모두 담은 전골 밀키트입니다.", 15900, 35, "hotpot vegetables", day(11, 8),
                    s(GYEONGGI, 40)),
            seed("간편식·밀키트·샐러드", "냉동 마르게리타 피자", "오븐에 10분이면 완성되는 화덕 피자입니다.", 9900, 20, "pizza", day(10, 18),
                    s(SEOUL, 60), s(GYEONGGI, 40)),
            // ───── 면·양념·오일 ─────
            seed("면·양념·오일", "엑스트라버진 올리브오일 500ml", "샐러드·파스타에 좋은 냉압착 올리브오일입니다.", 14900, 0, "olive oil bottle", day(9, 5),
                    s(GYEONGGI, 60)),
            seed("면·양념·오일", "이탈리안 스파게티면 500g", "듀럼밀로 만든 스파게티 면입니다.", 3900, 0, "spaghetti", day(9, 8),
                    s(SEOUL, 80)),
            seed("면·양념·오일", "신안 천일염 1kg", "간수를 뺀 국산 천일염입니다.", 5900, 15, "salt crystals", day(9, 12),
                    s(GYEONGGI, 80)),
            // ───── 생수·음료 ─────
            seed("생수·음료", "제주 화산암반수 2L 6병", "제주 화산암반층에서 뽑은 생수입니다.", 6900, 10, "water bottles", day(8, 20),
                    s(SEOUL, 120), s(GYEONGGI, 100), s(BUSAN, 80)),
            seed("생수·음료", "100% 착즙 오렌지주스 1L", "물을 넣지 않고 그대로 짠 오렌지주스입니다.", 5900, 0, "juice orange glass", day(9, 18),
                    s(SEOUL, 60)),
            seed("생수·음료", "레몬 탄산수 500ml 20병", "상큼한 레몬향 무가당 탄산수입니다.", 15900, 25, "soda water lemon", day(10, 10),
                    s(GYEONGGI, 70)),
            // ───── 커피·차 ─────
            seed("커피·차", "콜드브루 원액 1L", "물이나 우유에 타서 마시는 커피 원액입니다.", 15900, 0, "coffee cold brew", day(8, 20),
                    new Stock(SEOUL, 40, 4)),
            seed("커피·차", "싱글오리진 원두 1kg", "꽃향과 산미가 좋은 원두 커피입니다.", 29900, 20, "coffee beans", day(10, 22),
                    s(GYEONGGI, 40)),
            seed("커피·차", "제주 녹차 티백 50개", "제주 유기농 녹차 티백입니다.", 9900, 0, "tea green cup", day(9, 28),
                    s(BUSAN, 50)),
            // ───── 간식·과자·떡 ─────
            seed("간식·과자·떡", "찹쌀떡 10개입", "쫀득한 찹쌀에 팥소를 넣은 떡입니다.", 9900, 10, "mochi", day(10, 30),
                    s(SEOUL, 40)),
            seed("간식·과자·떡", "감자칩 대용량 6봉", "얇고 바삭한 오리지널 감자칩입니다.", 11900, 30, "chips potato", day(10, 2),
                    s(GYEONGGI, 80)),
            seed("간식·과자·떡", "다크 초콜릿 바 5개", "카카오 70% 다크 초콜릿입니다.", 12900, 15, "chocolate dark bar", day(9, 22),
                    s(SEOUL, 60)),
            // ───── 베이커리 ─────
            seed("베이커리", "버터 크루아상 6개입", "프랑스산 버터로 구운 크루아상입니다.", 12900, 20, "croissants", day(11, 12),
                    s(SEOUL, 30)),
            seed("베이커리", "통밀 식빵 600g", "통밀가루로 구운 담백한 식빵입니다.", 5900, 0, "bread loaf", day(11, 1),
                    s(GYEONGGI, 40)),
            seed("베이커리", "뉴욕 치즈케이크 1호", "진한 크림치즈로 만든 치즈케이크입니다.", 25900, 30, "cheesecake", day(11, 14),
                    s(SEOUL, 20)),
            // ───── 유제품 ─────
            seed("유제품", "무가당 플레인 요거트 1L", "설탕을 넣지 않은 꾸덕한 요거트입니다.", 6900, 0, "yogurt", day(9, 30),
                    s(SEOUL, 50), s(GYEONGGI, 50)),
            seed("유제품", "1등급 우유 2.3L", "1등급 원유로 만든 신선한 우유입니다.", 6500, 0, "milk bottle", day(8, 25),
                    s(SEOUL, 80), s(GYEONGGI, 60)),
            seed("유제품", "체다 슬라이스 치즈 20매", "샌드위치·버거용 체다 치즈입니다.", 8900, 20, "cheese slices", day(9, 14),
                    s(GYEONGGI, 60)),
            // ───── 와인·위스키·데낄라 ─────
            seed("와인·위스키·데낄라", "칠레 카베르네 소비뇽 750ml", "진한 과일향의 칠레 레드와인입니다.", 19900, 25, "wine red glass", day(10, 14),
                    s(SEOUL, 40)),
            seed("와인·위스키·데낄라", "싱글몰트 스카치 위스키 700ml", "12년 숙성 싱글몰트 위스키입니다.", 89000, 10, "whiskey glass", day(10, 16),
                    s(GYEONGGI, 15)),
            seed("와인·위스키·데낄라", "블랑코 데킬라 750ml", "칵테일에 잘 어울리는 블랑코 데킬라입니다.", 49000, 0, "tequila", day(10, 19),
                    s(SEOUL, 10)),
            // ───── 전통주 ─────
            seed("전통주", "생막걸리 750ml 4병", "국산 쌀로 빚은 생막걸리입니다.", 13900, 0, "makgeolli", day(10, 6),
                    s(GYEONGGI, 40)),
            seed("전통주", "증류식 소주 375ml", "쌀로 빚어 증류한 전통 소주입니다.", 22000, 15, "soju bottles green", day(10, 9),
                    s(GYEONGGI, 30)),
            seed("전통주", "매실주 700ml", "청매실로 담근 달콤한 매실주입니다.", 18000, 20, "liqueur bottles", day(10, 11),
                    s(BUSAN, 30)),
            // ───── 패션의류 ─────
            seed("패션의류", "기본 반팔 티셔츠", "면 100% 데일리 반팔 티셔츠입니다.", 15900, 0, "tshirt white", day(9, 1),
                    s(BUSAN, 70)),
            seed("패션의류", "데님 와이드 팬츠", "편하게 입는 와이드 핏 청바지입니다.", 39900, 20, "jeans denim", day(10, 21),
                    s(GYEONGGI, 40)),
            seed("패션의류", "경량 패딩 점퍼", "가볍고 따뜻한 경량 패딩입니다.", 79000, 35, "jacket puffer", day(11, 3),
                    s(SEOUL, 30)),
            // ───── 패션잡화 ─────
            seed("패션잡화", "캔버스 토트백", "노트북도 들어가는 넉넉한 토트백입니다.", 29900, 0, "tote bag canvas", day(9, 26),
                    s(SEOUL, 40)),
            seed("패션잡화", "소가죽 카드지갑", "카드 6장이 들어가는 슬림 지갑입니다.", 35000, 15, "wallet leather", day(10, 7),
                    s(GYEONGGI, 30)),
            seed("패션잡화", "울 머플러", "부드러운 울 소재 머플러입니다.", 29000, 40, "scarf wool", day(11, 6),
                    s(BUSAN, 30)),
            // ───── 레저·홈언더웨어 ─────
            seed("레저·홈언더웨어", "순면 파자마 세트", "구김이 적은 순면 잠옷 상하의 세트입니다.", 39900, 20, "pajamas", day(10, 24),
                    s(GYEONGGI, 30)),
            seed("레저·홈언더웨어", "요가 레깅스", "신축성 좋은 하이웨스트 레깅스입니다.", 29900, 0, "leggings", day(9, 29),
                    s(SEOUL, 40)),
            seed("레저·홈언더웨어", "극세사 수면양말 5켤레", "포근한 극세사 수면양말입니다.", 12900, 30, "socks", day(11, 9),
                    s(BUSAN, 60)),
            // ───── 키즈웨어 ─────
            seed("키즈웨어", "아동 후드 집업", "기모 안감의 아동 후드 집업입니다.", 32900, 20, "hoodie kids", day(10, 27),
                    s(GYEONGGI, 25)),
            seed("키즈웨어", "아동 레인부츠", "미끄럼 방지 밑창의 아동 장화입니다.", 25900, 0, "boots rain kids", day(9, 24),
                    s(SEOUL, 20)),
            seed("키즈웨어", "아동 면 반바지 2종", "땀 흡수가 좋은 면 반바지 2장입니다.", 19900, 15, "shorts kids", day(9, 16),
                    s(BUSAN, 30)),
            // ───── 주방용품 ─────
            seed("주방용품", "스테인리스 텀블러 500ml", "보온·보냉이 되는 이중 진공 텀블러입니다.", 18900, 0, "tumbler", day(9, 2),
                    s(SEOUL, 30), s(BUSAN, 40)),
            seed("주방용품", "무쇠 프라이팬 28cm", "오래 쓰는 무쇠 주물 프라이팬입니다.", 39900, 25, "skillet cast iron", day(10, 13),
                    s(GYEONGGI, 40)),
            seed("주방용품", "원목 도마 대형", "칼자국이 덜 남는 원목 도마입니다.", 24900, 0, "cutting board wooden", day(9, 19),
                    s(SEOUL, 30)),
            // ───── 생활용품·리빙 ─────
            seed("생활용품·리빙", "3겹 롤화장지 30롤", "부드럽고 도톰한 3겹 화장지입니다.", 21900, 0, "toilet paper", day(8, 2),
                    new Stock(GYEONGGI, 200, 10), s(BUSAN, 80)),
            seed("생활용품·리빙", "대용량 세탁세제 3L", "드럼·일반 세탁기 겸용 액체 세제입니다.", 17500, 20, "detergent laundry", day(8, 15),
                    new Stock(GYEONGGI, 4, 4)),                                   // 모두 예약됨 → 품절
            seed("생활용품·리빙", "호텔 수건 5장", "도톰하고 흡수가 좋은 40수 수건입니다.", 19900, 15, "towels", day(9, 21),
                    s(SEOUL, 50), s(GYEONGGI, 50)),
            // ───── 가전제품 ─────
            seed("가전제품", "고속 충전기 65W", "노트북과 휴대폰을 함께 충전할 수 있습니다.", 39000, 0, "charger phone", day(9, 5),
                    s(SEOUL, 0)),                                                 // 품절
            seed("가전제품", "에어프라이어 5L", "기름 없이 바삭하게 굽는 에어프라이어입니다.", 89000, 30, "fryer air kitchen", day(10, 4),
                    s(GYEONGGI, 10)),
            seed("가전제품", "블루투스 키보드", "기기 3대까지 연결되는 무선 키보드입니다.", 54000, 0, "keyboard", day(9, 12),
                    s(SEOUL, 2)),                                                 // 품절 임박
            // ───── 가구·인테리어 ─────
            seed("가구·인테리어", "원목 사이드 테이블", "소파 옆에 두기 좋은 원목 협탁입니다.", 69000, 20, "table wooden side", day(10, 26),
                    s(GYEONGGI, 15)),
            seed("가구·인테리어", "무드 플로어 스탠드", "은은한 빛의 거실용 장스탠드입니다.", 49000, 0, "lamp floor", day(10, 17),
                    s(SEOUL, 20)),
            seed("가구·인테리어", "패브릭 쿠션 커버 2장", "포근한 질감의 쿠션 커버입니다.", 19900, 35, "cushions sofa", day(11, 11),
                    s(GYEONGGI, 50)),
            // ───── 유아동 ─────
            seed("유아동", "원목 쌓기 블록 50pcs", "모서리를 둥글게 다듬은 원목 블록입니다.", 34900, 0, "blocks wooden toy", day(9, 27),
                    s(SEOUL, 30)),
            seed("유아동", "신생아 니트 덧신 2켤레", "부드러운 면 니트로 짠 아기 덧신입니다.", 12900, 20, "booties baby knitted", day(9, 9),
                    s(GYEONGGI, 100)),
            seed("유아동", "유아 젖병 260ml", "배앓이를 줄여 주는 유아 젖병입니다.", 15900, 10, "bottle baby milk", day(10, 23),
                    s(BUSAN, 30)),
            // ───── 반려동물 ─────
            seed("반려동물", "강아지 건식 사료 2kg", "소화가 잘 되는 전연령 강아지 사료입니다.", 25900, 15, "kibble dog food", day(10, 29),
                    s(GYEONGGI, 40)),
            // "cat litter" 로 찾으면 고양이 사진만 나와서, 사진이 잘 나오는 사료 상품으로 바꿨다
            seed("반려동물", "고양이 건식 사료 1.5kg", "헤어볼 관리에 좋은 전연령 고양이 사료입니다.", 19900, 0, "kibble bowl stainless", day(9, 23),
                    s(SEOUL, 50)),
            seed("반려동물", "반려견 로프 장난감 3종", "튼튼한 면 로프 터그 장난감입니다.", 9900, 30, "rope toy dog", day(11, 4),
                    s(BUSAN, 40)),
            // ───── 스포츠·레져·캠핑 ─────
            seed("스포츠·레져·캠핑", "접이식 캠핑 의자", "가볍게 접히는 캠핑용 의자입니다.", 39900, 25, "chair camping folding", day(10, 31),
                    s(GYEONGGI, 30)),
            seed("스포츠·레져·캠핑", "요가 매트 8mm", "쿠션감 좋은 미끄럼 방지 요가 매트입니다.", 29900, 0, "mat yoga", day(9, 17),
                    s(SEOUL, 40)),
            seed("스포츠·레져·캠핑", "충전식 캠핑 랜턴", "3단 밝기의 충전식 LED 랜턴입니다.", 32900, 20, "lantern camping", day(11, 7),
                    s(BUSAN, 25)),
            // ───── 스킨케어·메이크업 ─────
            seed("스킨케어·메이크업", "수분 크림 50ml", "건조한 피부를 촉촉하게 채워 주는 크림입니다.", 28000, 20, "cream jar skincare", day(10, 1),
                    s(SEOUL, 50)),
            seed("스킨케어·메이크업", "데일리 선크림 SPF50", "백탁 없이 가벼운 선크림입니다.", 18000, 0, "sunscreen", day(9, 11),
                    s(GYEONGGI, 60)),
            seed("스킨케어·메이크업", "매트 립스틱 3종", "오래 지속되는 매트 립스틱 세트입니다.", 24900, 30, "lipstick", day(11, 13),
                    s(SEOUL, 40)),
            // ───── 헤어·바디·구강 ─────
            seed("헤어·바디·구강", "약산성 샴푸 500ml", "두피에 순한 약산성 샴푸입니다.", 14900, 0, "shampoo bottle", day(9, 13),
                    s(GYEONGGI, 60)),
            seed("헤어·바디·구강", "대나무 칫솔 10개", "자연 분해되는 대나무 칫솔입니다.", 9900, 15, "toothbrush bamboo", day(9, 6),
                    s(SEOUL, 80)),
            seed("헤어·바디·구강", "수제 천연 비누 5개", "식물성 오일로 만든 수제 비누입니다.", 15900, 25, "soap handmade", day(10, 28),
                    s(BUSAN, 50)),
            // ───── 럭셔리뷰티 ─────
            seed("럭셔리뷰티", "오 드 퍼퓸 50ml", "은은한 플로럴 향의 향수입니다.", 129000, 10, "perfume bottle", day(11, 16),
                    s(SEOUL, 15)),
            seed("럭셔리뷰티", "안티에이징 세럼 30ml", "탄력을 채워 주는 고농축 세럼입니다.", 98000, 20, "serum dropper", day(11, 17),
                    s(GYEONGGI, 15)),
            seed("럭셔리뷰티", "골드 아이섀도 팔레트", "12가지 컬러의 아이섀도 팔레트입니다.", 59000, 0, "eyeshadow palette", day(11, 19),
                    s(SEOUL, 20)),
            // ───── 상품권 ─────
            seed("상품권", "모바일 상품권 3만원", "LOGISTICS 에서 쓰는 모바일 상품권입니다.", 30000, 0, "gift card envelope", day(8, 1),
                    s(SEOUL, 999)),
            seed("상품권", "모바일 상품권 5만원", "LOGISTICS 에서 쓰는 모바일 상품권입니다.", 50000, 0, "gift card envelope", day(8, 1),
                    s(SEOUL, 999)),
            seed("상품권", "모바일 상품권 10만원", "LOGISTICS 에서 쓰는 모바일 상품권입니다.", 100000, 0, "gift card envelope", day(8, 1),
                    s(SEOUL, 999))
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

    // 같은 이름의 상품이 있으면 건너뛰고, 없으면 상품과 재고를 새로 만든다
    private boolean addProductIfMissing(Seed seed, Map<String, Category> categories, Map<WarehouseRegion, Warehouse> warehouses) {
        if (productRepository.findFirstByName(seed.name()).isPresent()) {
            return false;
        }

        Product product = new Product(categories.get(seed.category()), seed.name(),
                seed.description(), seed.price(), null, null, seed.imageKeyword(), seed.createdAt());
        product.changeDiscountRate(seed.discountRate());
        productRepository.save(product);
        for (Stock stock : seed.stocks()) {
            Warehouse warehouse = warehouses.get(stock.region());
            if (warehouse != null) {
                inventoryRepository.save(new Inventory(product, warehouse, stock.quantity(), stock.reserved()));
            }
        }
        return true;
    }

    private static Seed seed(String category, String name, String description, int price, int discountRate,
                             String imageKeyword, LocalDateTime createdAt, Stock... stocks) {
        return new Seed(category, name, description, price, discountRate, imageKeyword, createdAt, List.of(stocks));
    }

    // 예약재고 없이 quantity 개 (가장 흔한 경우를 짧게 쓰기 위한 도우미)
    private static Stock s(WarehouseRegion region, int quantity) {
        return new Stock(region, quantity, 0);
    }

    // 2026년 month 월 dayOfMonth 일 오전 9시 (상품 등록일)
    private static LocalDateTime day(int month, int dayOfMonth) {
        return LocalDateTime.of(2026, month, dayOfMonth, 9, 0);
    }
}
