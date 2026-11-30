package com.logistics.backend.order.repository;

import com.logistics.backend.order.dto.ProductSalesCount;
import com.logistics.backend.order.entity.OrderItem;
import com.logistics.backend.order.entity.OrderStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface OrderItemRepository extends JpaRepository<OrderItem, Long> {

    // 이 상품이 주문된 적이 있는지 (주문 이력이 있으면 상품을 지울 수 없다)
    boolean existsByProductId(Long productId);

    // 통계용: 환불되지 않은 주문의 주문 상품 전부 (상품·카테고리·출고 센터까지 한 번에)
    @Query("select i from OrderItem i join fetch i.order o join fetch i.product p join fetch p.category"
            + " join fetch i.warehouse where o.status not in :excluded")
    List<OrderItem> findAllForAnalytics(Collection<OrderStatus> excluded);

    // 홈 "지금 많이 팔리는 상품": 기간 동안 상품별 판매 수량 합계, 많이 팔린 순
    @Query("select new com.logistics.backend.order.dto.ProductSalesCount(i.product.id, sum(i.quantity))"
            + " from OrderItem i join i.order o where o.status not in :excluded and o.createdAt >= :since"
            + " group by i.product.id order by sum(i.quantity) desc, i.product.id")
    List<ProductSalesCount> sumQuantityGroupByProductSince(LocalDateTime since, Collection<OrderStatus> excluded);

    // 수요 예측 상세: 한 상품이 기간 [from, to) 동안 팔린 주문 상품 (취소·회수완료 등 excluded 상태는 빼고)
    @Query("select i from OrderItem i join fetch i.order o where i.product.id = :productId"
            + " and o.status not in :excluded and o.createdAt >= :from and o.createdAt < :to")
    List<OrderItem> findSoldItemsByProduct(Long productId, Collection<OrderStatus> excluded,
                                           LocalDateTime from, LocalDateTime to);
}
