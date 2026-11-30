package com.logistics.backend.forecast.service;

import com.logistics.backend.forecast.dto.ForecastRunResponse;
import com.logistics.backend.forecast.repository.DemandForecastRepository;
import com.logistics.backend.global.exception.BusinessException;
import com.logistics.backend.global.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

// 서버에서 Python 예측 스크립트(ai/src/predict_daily.py)를 실행한다
// Python 이 demand_forecasts 테이블에 직접 저장하고, 여기서는 "끝났는지"와 "몇 줄 저장됐는지"만 확인한다
// (관리자 버튼 POST /api/admin/forecasts/run 과 매일 새벽 스케줄러가 같이 쓴다)
@Slf4j
@Service
public class ForecastRunService {

    private static final long TIMEOUT_MINUTES = 3;
    private static final int ERROR_MESSAGE_MAX_LENGTH = 300;

    private final DemandForecastRepository forecastRepository;
    private final String python;
    private final String script;
    private final boolean demo;
    private final String dbPassword;

    public ForecastRunService(DemandForecastRepository forecastRepository,
                              @Value("${app.forecast.python:python}") String python,
                              @Value("${app.forecast.script:../ai/src/predict_daily.py}") String script,
                              @Value("${app.forecast.demo:false}") boolean demo,
                              @Value("${spring.datasource.password:}") String dbPassword) {
        this.forecastRepository = forecastRepository;
        this.python = python;
        this.script = script;
        this.demo = demo;
        this.dbPassword = dbPassword;
    }

    // synchronized: 버튼을 여러 번 눌러도 예측은 한 번에 하나씩만 돈다
    public synchronized ForecastRunResponse run() {
        List<String> command = new ArrayList<>(List.of(python, script));
        if (demo) {
            command.add("--demo");
        }

        Path logFile = null;
        try {
            // 출력은 임시 파일에 받는다 (출력을 안 읽고 기다리면 버퍼가 차서 멈출 수 있기 때문)
            logFile = Files.createTempFile("forecast-run-", ".log");
            ProcessBuilder builder = new ProcessBuilder(command);
            builder.redirectErrorStream(true); // 에러 출력도 같은 파일로
            builder.redirectOutput(logFile.toFile());
            // backend/.env 의 DB_PASSWORD 는 Spring 만 읽은 값이라, 자식 프로세스에 직접 넘겨준다
            builder.environment().put("DB_PASSWORD", dbPassword);
            builder.environment().put("PYTHONIOENCODING", "utf-8"); // 윈도우에서 한글 출력 깨짐 방지

            log.info("수요 예측 실행: {}", command);
            Process process = builder.start();
            if (!process.waitFor(TIMEOUT_MINUTES, TimeUnit.MINUTES)) {
                process.destroyForcibly();
                throw fail(TIMEOUT_MINUTES + "분 안에 끝나지 않았습니다.");
            }
            if (process.exitValue() != 0) {
                throw fail("종료 코드 " + process.exitValue() + " - " + lastLines(logFile));
            }
        } catch (IOException e) {
            throw fail("파이썬을 실행하지 못했습니다 (" + python + " " + script + "): " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw fail("실행이 중단되었습니다.");
        } finally {
            deleteQuietly(logFile);
        }

        LocalDate baseDate = forecastRepository.findLatestBaseDate()
                .orElseThrow(() -> fail("실행은 끝났지만 저장된 예측이 없습니다."));
        long rows = forecastRepository.countByBaseDate(baseDate);
        log.info("수요 예측 완료: 기준일 {}, {}행", baseDate, rows);
        return new ForecastRunResponse(baseDate, rows);
    }

    private BusinessException fail(String reason) {
        String message = "판매량 예측 실행 실패: " + reason;
        if (message.length() > ERROR_MESSAGE_MAX_LENGTH) {
            message = message.substring(0, ERROR_MESSAGE_MAX_LENGTH) + "...";
        }
        log.warn(message);
        return new BusinessException(ErrorCode.FORECAST_RUN_FAILED, message);
    }

    // 실패 원인은 보통 출력의 마지막 몇 줄에 있다 (Python 에러 메시지)
    private static String lastLines(Path logFile) throws IOException {
        List<String> lines = Files.readAllLines(logFile, StandardCharsets.UTF_8);
        int from = Math.max(0, lines.size() - 3);
        return String.join(" / ", lines.subList(from, lines.size())).trim();
    }

    private static void deleteQuietly(Path file) {
        if (file == null) {
            return;
        }
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignored) {
            // 임시 파일이라 못 지워도 괜찮다
        }
    }
}
