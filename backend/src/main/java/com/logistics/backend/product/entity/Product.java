package com.logistics.backend.product.entity;

import com.logistics.backend.category.entity.Category;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;

import java.time.LocalDateTime;

@Entity
@Table(name = "products")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String description;

    @Column(nullable = false)
    private int price; // 정가

    @ColumnDefault("0")
    @Column(nullable = false)
    private int discountRate; // 할인율 % (0 = 할인 없음, 최대 90). 판매가 = 정가에서 할인율만큼 뺀 값

    private String optionName; // 옵션이 없으면 null

    private String imageUrl; // 이미지가 없으면 null

    @Column(length = 100)
    private String imageKeyword; // 사진 자동 검색어 (영어 권장, 예: "hair dryer"). 없으면 상품 이름으로 검색

    @Column(nullable = false)
    private LocalDateTime createdAt;

    public Product(Category category, String name, String description, int price,
                   String optionName, String imageUrl, LocalDateTime createdAt) {
        this(category, name, description, price, optionName, imageUrl, null, createdAt);
    }

    public Product(Category category, String name, String description, int price,
                   String optionName, String imageUrl, String imageKeyword, LocalDateTime createdAt) {
        this.category = category;
        this.name = name;
        this.description = description;
        this.price = price;
        this.optionName = optionName;
        this.imageUrl = imageUrl;
        this.imageKeyword = imageKeyword;
        this.createdAt = createdAt;
    }

    // 실제로 받는 가격: 정가 × (100 - 할인율)% 를 10원 단위로 내림 (예: 19,900원 20% → 15,920원 → 15,920원)
    public int getSalePrice() {
        int discounted = price * (100 - discountRate) / 100;
        return discounted / 10 * 10;
    }

    // 할인율 바꾸기 (0~90%). 관리자 상품 등록·수정, 샘플 데이터에서 쓴다
    public void changeDiscountRate(int discountRate) {
        if (discountRate < 0 || discountRate > 90) {
            throw new IllegalArgumentException("할인율은 0~90% 사이여야 합니다.");
        }
        this.discountRate = discountRate;
    }

    // 관리자 이미지 업로드
    public void changeImage(String imageUrl) {
        this.imageUrl = imageUrl;
    }

    // 샘플 데이터: 예전에 넣은 상품에 검색어가 비어 있으면 채운다
    public void fillImageKeywordIfEmpty(String imageKeyword) {
        if (this.imageKeyword == null) {
            this.imageKeyword = imageKeyword;
        }
    }

    // 관리자 상품 수정
    public void update(Category category, String name, String description, int price,
                       String optionName, String imageUrl, String imageKeyword) {
        this.category = category;
        this.name = name;
        this.description = description;
        this.price = price;
        this.optionName = optionName;
        this.imageUrl = imageUrl;
        this.imageKeyword = imageKeyword;
    }
}
