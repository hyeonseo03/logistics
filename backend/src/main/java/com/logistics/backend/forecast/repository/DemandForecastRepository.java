package com.logistics.backend.forecast.repository;

import com.logistics.backend.forecast.entity.DemandForecast;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface DemandForecastRepository extends JpaRepository<DemandForecast, Long> {

    // 가장 최근 기준일. 예측이 하나도 없으면 max 가 null → Optional.empty
    @Query("select max(f.baseDate) from DemandForecast f")
    Optional<LocalDate> findLatestBaseDate();

    // 그 기준일의 예측 전체 (상품도 한 번에 가져온다: 상품명·사진 응답용). 상품 → 날짜 순
    @Query("select f from DemandForecast f join fetch f.product p"
            + " where f.baseDate = :baseDate order by p.id, f.forecastDate")
    List<DemandForecast> findAllByBaseDateWithProduct(LocalDate baseDate);

    // 상품 하나의 예측 (상세 화면)
    List<DemandForecast> findAllByBaseDateAndProductIdOrderByForecastDate(LocalDate baseDate, Long productId);

    long countByBaseDate(LocalDate baseDate);

    // 상품 삭제 시 그 상품의 예측도 같이 지운다 (외래키 때문에)
    @Modifying
    @Query("delete from DemandForecast f where f.product.id = :productId")
    int deleteAllByProductId(Long productId);
}
