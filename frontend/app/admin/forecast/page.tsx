"use client";

import { useEffect, useRef, useState } from "react";
import ForecastChart from "@/components/admin/ForecastChart";
import SummaryCard from "@/components/admin/SummaryCard";
import FilterButton from "@/components/common/FilterButton";
import { useToast } from "@/components/common/Toast";
import ProductImage from "@/components/product/ProductImage";
import { getForecastDetail, getForecasts, runForecast } from "@/lib/api";
import { forecastStatusColor, forecastStatusLabel, forecastStatuses } from "@/lib/labels";
import type { ForecastDetail, ForecastList, ForecastStatus } from "@/types/forecast";

// 소수 첫째 자리까지 ("13.96" → "14", "2.35" → "2.4")
function oneDecimal(value: number) {
  return (Math.round(value * 10) / 10).toLocaleString("ko-KR");
}

// 품절 예상까지 남은 날: 0 → "D-day", 3 → "D-3"
function dDay(days: number) {
  return days === 0 ? "D-day" : `D-${days}`;
}

// "2026-12-06" → "12/6"
function shortDate(date: string) {
  const [, month, day] = date.split("-");
  return `${Number(month)}/${Number(day)}`;
}

export default function AdminForecastPage() {
  const [data, setData] = useState<ForecastList | null>(null);
  const [loadError, setLoadError] = useState("");
  const [status, setStatus] = useState<ForecastStatus | undefined>(undefined); // undefined = 전체
  const [running, setRunning] = useState(false);
  const [reloadKey, setReloadKey] = useState(0); // 값을 바꾸면 목록을 다시 불러온다 (예측 실행 후)

  // 행을 누르면 보여줄 상세
  const [selectedId, setSelectedId] = useState<number | null>(null);
  const [detail, setDetail] = useState<ForecastDetail | null>(null);
  const [detailError, setDetailError] = useState("");
  const detailRef = useRef<HTMLElement>(null);

  const { showToast } = useToast();

  // 목록 불러오기
  useEffect(() => {
    let ignore = false;
    getForecasts()
      .then((result) => {
        if (ignore) return;
        setData(result);
        setLoadError("");
      })
      .catch((err) => {
        if (!ignore) setLoadError(err instanceof Error ? err.message : "예측 결과를 불러오지 못했습니다.");
      });
    return () => {
      ignore = true;
    };
  }, [reloadKey]);

  // 선택한 상품의 상세 불러오기 (오래된 응답은 무시)
  useEffect(() => {
    if (selectedId === null) return;
    let ignore = false;
    getForecastDetail(selectedId)
      .then((result) => {
        if (ignore) return;
        setDetail(result);
        setDetailError("");
        detailRef.current?.scrollIntoView({ behavior: "smooth", block: "start" }); // 아래 상세로 화면 이동
      })
      .catch((err) => {
        if (!ignore) setDetailError(err instanceof Error ? err.message : "상세를 불러오지 못했습니다.");
      });
    return () => {
      ignore = true;
    };
  }, [selectedId, reloadKey]);

  // 같은 행을 다시 누르면 상세를 닫는다
  function handleSelect(productId: number) {
    setDetail(null);
    setDetailError("");
    setSelectedId(selectedId === productId ? null : productId);
  }

  async function handleRun() {
    setRunning(true);
    showToast("예측을 실행합니다. 최대 3분 정도 걸릴 수 있어요.");
    try {
      const result = await runForecast();
      showToast(`예측 완료: 기준일 ${result.baseDate}, ${result.rows}줄 저장`);
      setReloadKey((key) => key + 1);
    } catch (err) {
      showToast(err instanceof Error ? err.message : "예측 실행에 실패했습니다.", "error");
    } finally {
      setRunning(false);
    }
  }

  const items = data?.items ?? [];
  const countOf = (s: ForecastStatus) => items.filter((item) => item.status === s).length;
  const visibleItems = status === undefined ? items : items.filter((item) => item.status === status);

  return (
    <div className="p-4 sm:p-8">
      {/* 제목 + 실행 버튼 */}
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold">수요 예측</h1>
          <p className="mt-1 text-sm text-gray-500">
            AI 가 상품별로 앞으로 14일 판매량을 예측해, 품절 예상일과 보충 추천 수량을 알려 줍니다.
          </p>
          {data?.baseDate && (
            <p className="mt-1 text-sm text-gray-500">
              기준일 <span className="font-semibold text-gray-800">{data.baseDate}</span> · 모델{" "}
              <span className="font-semibold text-gray-800">{data.modelName}</span>
            </p>
          )}
        </div>
        <button
          type="button"
          onClick={handleRun}
          disabled={running}
          className="whitespace-nowrap rounded bg-blue-600 px-4 py-2 text-sm font-semibold text-white hover:bg-blue-700 disabled:opacity-50"
        >
          {running ? "예측 실행 중..." : "예측 다시 실행"}
        </button>
      </div>

      {loadError && <p className="mt-4 rounded border border-red-200 bg-red-50 p-3 text-sm text-red-700">{loadError}</p>}

      {!data ? (
        !loadError && <p className="mt-10 text-gray-500">불러오는 중...</p>
      ) : items.length === 0 ? (
        <p className="mt-10 rounded border bg-white p-6 text-gray-600">
          아직 예측 결과가 없습니다. &apos;예측 다시 실행&apos;을 눌러 주세요.
        </p>
      ) : (
        <>
          {/* 요약 카드 */}
          <div className="mt-6 grid grid-cols-3 gap-4">
            <SummaryCard label="위험 (7일 안 품절)" value={countOf("DANGER")} unit="개" warning />
            <SummaryCard label="주의 (14일 안 품절)" value={countOf("WARNING")} unit="개" />
            <SummaryCard label="여유" value={countOf("SAFE")} unit="개" />
          </div>

          {/* 상태 필터 */}
          <div className="mt-6 flex flex-wrap gap-2">
            <FilterButton label={`전체 ${items.length}`} active={status === undefined} onClick={() => setStatus(undefined)} />
            {forecastStatuses.map((s) => (
              <FilterButton
                key={s}
                label={`${forecastStatusLabel[s]} ${countOf(s)}`}
                active={status === s}
                onClick={() => setStatus(s)}
              />
            ))}
          </div>

          {/* 표 */}
          <p className="mt-4 text-sm text-gray-500">행을 누르면 아래에 판매 그래프가 나옵니다.</p>
          <div className="mt-2 overflow-x-auto rounded border bg-white">
            <table className="w-full text-left text-sm">
              <thead className="bg-gray-100 text-gray-600">
                <tr>
                  <th className="px-4 py-3">상품</th>
                  <th className="px-4 py-3 text-right">판매 가능 재고</th>
                  <th className="px-4 py-3 text-right">7일 예상</th>
                  <th className="px-4 py-3 text-right">14일 예상</th>
                  <th className="px-4 py-3">품절 예상일</th>
                  <th className="px-4 py-3 text-right">보충 추천</th>
                  <th className="px-4 py-3">상태</th>
                </tr>
              </thead>
              <tbody className="divide-y">
                {visibleItems.length === 0 && (
                  <tr>
                    <td colSpan={7} className="px-4 py-6 text-center text-gray-500">
                      해당하는 상품이 없습니다.
                    </td>
                  </tr>
                )}
                {visibleItems.map((item) => (
                  <tr
                    key={item.productId}
                    onClick={() => handleSelect(item.productId)}
                    className={`cursor-pointer hover:bg-gray-50 ${selectedId === item.productId ? "bg-blue-50" : ""}`}
                  >
                    <td className="px-4 py-2">
                      <div className="flex items-center gap-3">
                        <div className="w-10 shrink-0">
                          <ProductImage imageUrl={item.imageUrl} name={item.productName} size="small" />
                        </div>
                        <span className="font-medium">{item.productName}</span>
                      </div>
                    </td>
                    <td className="whitespace-nowrap px-4 py-2 text-right">{item.availableStock.toLocaleString("ko-KR")}개</td>
                    <td className="whitespace-nowrap px-4 py-2 text-right">{oneDecimal(item.forecast7Days)}개</td>
                    <td className="whitespace-nowrap px-4 py-2 text-right">{oneDecimal(item.forecast14Days)}개</td>
                    <td className="whitespace-nowrap px-4 py-2">
                      {item.stockoutDate !== null && item.daysUntilStockout !== null ? (
                        <>
                          <span className="font-semibold">{dDay(item.daysUntilStockout)}</span>
                          <span className="ml-1 text-xs text-gray-500">({shortDate(item.stockoutDate)})</span>
                        </>
                      ) : (
                        <span className="text-gray-400">14일 이상 여유</span>
                      )}
                    </td>
                    <td className="whitespace-nowrap px-4 py-2 text-right font-semibold">
                      {item.reorderQuantity > 0 ? `${item.reorderQuantity.toLocaleString("ko-KR")}개` : "-"}
                    </td>
                    <td className="px-4 py-2">
                      <span className={`whitespace-nowrap rounded px-2 py-0.5 ${forecastStatusColor[item.status]}`}>
                        {forecastStatusLabel[item.status]}
                      </span>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          {/* 선택한 상품의 상세 그래프 */}
          {selectedId !== null && (
            <section ref={detailRef} className="mt-8 scroll-mt-4 rounded-lg border bg-white p-4 sm:p-6">
              {detailError ? (
                <p className="text-sm text-red-700">{detailError}</p>
              ) : !detail ? (
                <p className="text-gray-500">불러오는 중...</p>
              ) : (
                <>
                  <div className="flex flex-wrap items-baseline justify-between gap-2">
                    <h2 className="font-semibold">{detail.productName}</h2>
                    <button
                      type="button"
                      onClick={() => handleSelect(detail.productId)}
                      className="text-sm text-gray-500 hover:text-gray-800"
                    >
                      닫기 ✕
                    </button>
                  </div>
                  <p className="mt-1 text-sm text-gray-500">
                    판매 가능 재고 {detail.availableStock.toLocaleString("ko-KR")}개 · 14일 예상{" "}
                    {oneDecimal(detail.forecast14Days)}개 · 보충 추천 {detail.reorderQuantity.toLocaleString("ko-KR")}개
                  </p>
                  <div className="mt-6">
                    <ForecastChart sales={detail.recentSales} forecast={detail.daily} />
                  </div>
                </>
              )}
            </section>
          )}
        </>
      )}
    </div>
  );
}
