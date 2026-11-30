package com.logistics.backend.forecast.service;

import com.logistics.backend.global.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 매일 새벽 3시에 판매량 예측을 자동으로 실행한다
// app.forecast.scheduler.enabled=true 일 때만 이 빈이 만들어진다 (기본 false → 테스트·평소 개발 중에는 안 돈다)
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.forecast.scheduler.enabled", havingValue = "true")
public class ForecastScheduler {

    private final ForecastRunService forecastRunService;

    @Scheduled(cron = "0 0 3 * * *", zone = "Asia/Seoul") // 초 분 시 일 월 요일
    public void runDaily() {
        try {
            forecastRunService.run();
        } catch (BusinessException e) {
            // 스케줄 작업은 응답을 받을 사람이 없으니 로그만 남기고, 다음 날 다시 시도한다
            log.error("매일 수요 예측 실패: {}", e.getMessage());
        }
    }
}
