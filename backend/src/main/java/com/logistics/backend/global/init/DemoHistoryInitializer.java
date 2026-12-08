package com.logistics.backend.global.init;

import com.logistics.backend.cart.entity.CartItem;
import com.logistics.backend.cart.repository.CartItemRepository;
import com.logistics.backend.inventory.entity.Inventory;
import com.logistics.backend.inventory.repository.InventoryRepository;
import com.logistics.backend.order.dto.CreateOrderRequest;
import com.logistics.backend.order.dto.OrderResponse;
import com.logistics.backend.order.entity.OrderStatus;
import com.logistics.backend.order.entity.PaymentMethod;
import com.logistics.backend.order.repository.OrderRepository;
import com.logistics.backend.order.service.OrderService;
import com.logistics.backend.order.service.OrderTransitionService;
import com.logistics.backend.product.entity.Product;
import com.logistics.backend.product.repository.ProductRepository;
import com.logistics.backend.user.entity.Role;
import com.logistics.backend.user.entity.User;
import com.logistics.backend.user.entity.UserAddress;
import com.logistics.backend.user.repository.UserAddressRepository;
import com.logistics.backend.user.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.UUID;

// 시연용 과거 판매 기록: AI 수요 예측이 실제 주문 기록만으로 동작하도록 최근 90일치 주문(배송완료)을 만든다
//
// 판매 수량은 ai/src/make_shop_history.py 가 DACON 판매 패턴을 쇼핑몰 규모로 줄여 만든 CSV(slot,days_ago,quantity)에서 읽는다.
//   slot 0 = id 가 가장 작은 상품, slot 1 = 그다음 상품 ...
// 실행 방법: 서버 실행 인자에 --app.demo-history.file=../ai/data/processed/shop_history.csv
//   (값이 비어 있으면 아무것도 하지 않는다. 이미 만들었으면 마지막 날 다음 날부터 어제까지 빈 날만 채운다)
//
// 주문은 샘플 주문처럼 실제 서비스(OrderService, OrderTransitionService)를 그대로 거쳐 만든다 → 결제·배송·이력이 맞춰진다.
// 주문을 만드는 동안만 재고를 넉넉히 늘려 두었다가, 끝나면 원래 재고 숫자로 되돌린다 (지금 재고에는 영향 없음)
@Slf4j
@Component
@Order(4) // 관리자(1) → 상품·재고(2) → 샘플 주문(3) 다음
public class DemoHistoryInitializer implements CommandLineRunner {

    private static final String CUSTOMER_EMAIL = "history%d@logistics.local";
    private static final int TEMPORARY_EXTRA_STOCK = 100_000;
    private static final int MAX_PRODUCTS_PER_ORDER = 3;

    // 과거 주문을 낼 고객 6명 (서울·경기·부산 → 출고 센터가 고르게 나뉜다). 비밀번호는 무작위라 로그인할 수 없다
    private static final List<String[]> CUSTOMERS = List.of(
            new String[]{"박서연", "010-3000-0001", "서울시 마포구 월드컵로 10"},
            new String[]{"최도윤", "010-3000-0002", "서울시 송파구 올림픽로 20"},
            new String[]{"정하은", "010-3000-0003", "경기도 성남시 분당구 판교로 30"},
            new String[]{"강시우", "010-3000-0004", "경기도 수원시 영통구 광교로 40"},
            new String[]{"윤지아", "010-3000-0005", "부산시 해운대구 센텀로 50"},
            new String[]{"임주원", "010-3000-0006", "부산시 부산진구 중앙대로 60"}
    );

    private final String historyFile;
    private final OrderService orderService;
    private final OrderTransitionService transitionService;
    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final InventoryRepository inventoryRepository;
    private final CartItemRepository cartItemRepository;
    private final UserRepository userRepository;
    private final UserAddressRepository addressRepository;
    private final PasswordEncoder passwordEncoder;

    public DemoHistoryInitializer(@Value("${app.demo-history.file:}") String historyFile,
                                  OrderService orderService, OrderTransitionService transitionService,
                                  OrderRepository orderRepository, ProductRepository productRepository, InventoryRepository inventoryRepository,
                                  CartItemRepository cartItemRepository, UserRepository userRepository,
                                  UserAddressRepository addressRepository, PasswordEncoder passwordEncoder) {
        this.historyFile = historyFile;
        this.orderService = orderService;
        this.transitionService = transitionService;
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.inventoryRepository = inventoryRepository;
        this.cartItemRepository = cartItemRepository;
        this.userRepository = userRepository;
        this.addressRepository = addressRepository;
        this.passwordEncoder = passwordEncoder;
    }

    // CSV 한 줄: 어떤 상품(slot)이 며칠 전(daysAgo)에 몇 개(quantity) 팔렸나
    private record Sale(int slot, int daysAgo, int quantity) {
    }

    @Override
    public void run(String... args) {
        if (historyFile.isBlank()) {
            return; // 설정하지 않으면 실행하지 않는다 (평소·테스트)
        }
        List<Sale> sales;
        try {
            sales = readCsv(Path.of(historyFile));
        } catch (IOException e) {
            log.warn("과거 판매 기록 파일을 읽지 못했습니다 ({}): {}", historyFile, e.getMessage());
            return;
        }

        List<User> customers = createCustomers();

        // 이미 만든 기록이 있으면, 마지막 날 다음 날부터 어제까지 빈 날만 채운다 (시연 날 다시 실행하면 어제까지 이어진다)
        //   빈 날은 CSV 의 최근 며칠 패턴을 그대로 쓴다 (days_ago 가 같은 줄)
        LocalDate lastDay = lastHistoryDay(customers);
        if (lastDay != null) {
            LocalDate today = LocalDate.now();
            sales = sales.stream().filter(sale -> today.minusDays(sale.daysAgo()).isAfter(lastDay)).toList();
            if (sales.isEmpty()) {
                log.info("과거 판매 기록이 이미 어제까지 있어 건너뜁니다 (마지막 날 {}).", lastDay);
                return;
            }
            log.info("과거 판매 기록의 마지막 날이 {} 라서, 그다음 날부터 어제까지 채웁니다.", lastDay);
        }

        List<Product> products = productRepository.findAll(Sort.by("id"));
        Map<Long, Integer> originalStock = increaseStockTemporarily();
        try {
            int created = createOrders(sales, products, customers);
            log.info("과거 판매 기록: 주문 {}건을 만들었습니다 (최근 {}일).", created,
                    sales.stream().mapToInt(Sale::daysAgo).max().orElse(0));
        } finally {
            restoreStock(originalStock); // 중간에 실패해도 재고는 원래대로
        }
    }

    // 날짜별로 그날 팔린 상품들을 1~3개씩 묶어 주문 하나로 만든다
    private int createOrders(List<Sale> sales, List<Product> products, List<User> customers) {
        Random random = new Random(7); // 항상 같은 결과가 나오게 고정
        Map<Integer, List<Sale>> byDay = new TreeMap<>(Collections.reverseOrder()); // 오래된 날부터
        for (Sale sale : sales) {
            if (sale.slot() < products.size()) {
                byDay.computeIfAbsent(sale.daysAgo(), key -> new ArrayList<>()).add(sale);
            }
        }

        int created = 0;
        for (Map.Entry<Integer, List<Sale>> day : byDay.entrySet()) {
            List<Sale> daySales = new ArrayList<>(day.getValue());
            Collections.shuffle(daySales, random);
            int index = 0;
            while (index < daySales.size()) {
                int size = Math.min(1 + random.nextInt(MAX_PRODUCTS_PER_ORDER), daySales.size() - index);
                List<Sale> lines = daySales.subList(index, index + size);
                index += size;

                User customer = customers.get(random.nextInt(customers.size()));
                LocalDateTime orderedAt = LocalDate.now().minusDays(day.getKey()).atTime(8 + random.nextInt(14), random.nextInt(60));
                try {
                    createDeliveredOrder(customer, lines, products, orderedAt);
                    created++;
                } catch (RuntimeException e) {
                    log.warn("과거 주문 하나를 만들지 못했습니다: {}", e.getMessage());
                }
            }
            if (day.getKey() % 10 == 0) {
                log.info("과거 판매 기록 만드는 중... {}일 전까지 주문 {}건", day.getKey(), created);
            }
        }
        return created;
    }

    // 장바구니에 담고 → 주문 → 포장 → 출고 → 배송중 → 배송완료 (실제 주문과 같은 순서, 시각만 과거)
    private void createDeliveredOrder(User customer, List<Sale> lines, List<Product> products, LocalDateTime orderedAt) {
        for (Sale line : lines) {
            cartItemRepository.save(new CartItem(customer, products.get(line.slot()), line.quantity()));
        }
        PaymentMethod method = (orderedAt.getDayOfMonth() % 3 == 0) ? PaymentMethod.BANK_TRANSFER : PaymentMethod.CARD;
        OrderResponse order = orderService.createOrder(customer.getId(),
                new CreateOrderRequest(addressIdOf(customer), null, null, null, method, null), orderedAt);

        transitionService.changeStatus(order.id(), OrderStatus.PACKING, null, orderedAt.plusHours(1));
        transitionService.changeStatus(order.id(), OrderStatus.SHIPPED, null, orderedAt.plusHours(3));
        transitionService.changeStatus(order.id(), OrderStatus.IN_TRANSIT, null, orderedAt.plusHours(5));
        transitionService.changeStatus(order.id(), OrderStatus.DELIVERED, null, orderedAt.plusHours(20));
    }

    // 주문할 때 재고 부족이 나지 않게 모든 재고를 잠시 늘려 둔다. 원래 숫자를 돌려준다 (재고 id → 현재재고)
    private Map<Long, Integer> increaseStockTemporarily() {
        Map<Long, Integer> original = new HashMap<>();
        List<Inventory> inventories = inventoryRepository.findAll();
        for (Inventory inventory : inventories) {
            original.put(inventory.getId(), inventory.getQuantity());
            inventory.changeQuantity(inventory.getQuantity() + TEMPORARY_EXTRA_STOCK);
        }
        inventoryRepository.saveAll(inventories);
        return original;
    }

    // 배송완료 주문은 출고 때 현재재고·예약재고가 함께 줄어 예약은 원래대로 돌아온다. 현재재고만 처음 숫자로 맞춘다
    private void restoreStock(Map<Long, Integer> original) {
        List<Inventory> inventories = inventoryRepository.findAll();
        for (Inventory inventory : inventories) {
            Integer quantity = original.get(inventory.getId());
            if (quantity != null) {
                inventory.changeQuantity(quantity);
            }
        }
        inventoryRepository.saveAll(inventories);
    }

    private List<User> createCustomers() {
        List<User> users = new ArrayList<>();
        for (int i = 0; i < CUSTOMERS.size(); i++) {
            String[] c = CUSTOMERS.get(i);
            String email = CUSTOMER_EMAIL.formatted(i + 1);
            User user = userRepository.findByEmail(email).orElseGet(() -> {
                // 비밀번호를 무작위 값으로 만든다 → 이 계정으로는 로그인할 수 없다
                User saved = userRepository.save(new User(email, passwordEncoder.encode(UUID.randomUUID().toString()),
                        c[0], c[1], Role.USER));
                UserAddress home = new UserAddress(saved, "집", c[0], c[1], c[2]);
                home.setDefault(true);
                addressRepository.save(home);
                return saved;
            });
            users.add(user);
        }
        return users;
    }

    // 과거 판매 기록 고객들의 가장 최근 주문 날짜 (아직 없으면 null)
    private LocalDate lastHistoryDay(List<User> customers) {
        List<Long> ids = customers.stream().map(User::getId).toList();
        LocalDateTime latest = orderRepository.findLatestCreatedAtByUserIds(ids);
        return latest == null ? null : latest.toLocalDate();
    }

    private Long addressIdOf(User user) {
        return addressRepository.findAllByUserIdOrderByDefault(user.getId()).get(0).getId();
    }

    private static List<Sale> readCsv(Path file) throws IOException {
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        List<Sale> sales = new ArrayList<>();
        for (String line : lines.subList(1, lines.size())) { // 첫 줄은 제목 (slot,days_ago,quantity)
            if (line.isBlank()) {
                continue;
            }
            String[] cols = line.trim().split(",");
            sales.add(new Sale(Integer.parseInt(cols[0]), Integer.parseInt(cols[1]), Integer.parseInt(cols[2])));
        }
        return sales;
    }
}
