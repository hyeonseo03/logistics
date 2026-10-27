package com.logistics.backend.category.repository;

import com.logistics.backend.category.entity.Category;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CategoryRepository extends JpaRepository<Category, Long> {

    // 샘플 데이터: 같은 이름의 카테고리가 이미 있는지 확인
    Optional<Category> findFirstByName(String name);
}
