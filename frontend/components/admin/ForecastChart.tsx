import type { DailyForecast, DailySales } from "@/types/forecast";

// "2026-09-29" → "9/29"
function shortDate(date: string) {
  const [, month, day] = date.split("-");
  return `${Number(month)}/${Number(day)}`;
}

// 소수 첫째 자리까지 ("2.35" → "2.4", "3" → "3")
function oneDecimal(value: number) {
  return (Math.round(value * 10) / 10).toLocaleString("ko-KR");
}

type Bar = { date: string; value: number; predicted: boolean };

// 최근 실제 판매(회색) + 앞으로 예측(파란색)을 한 그래프로 (라이브러리 없이 div 높이로 그린다)
// 실제 판매와 예측 사이에 "오늘"(예측 시작일) 세로선을 넣는다
// 막대에 마우스를 올리면 날짜와 숫자가 보인다
export default function ForecastChart({ sales, forecast }: { sales: DailySales[]; forecast: DailyForecast[] }) {
  const pastBars: Bar[] = sales.map((s) => ({ date: s.date, value: s.quantity, predicted: false }));
  const futureBars: Bar[] = forecast.map((f) => ({ date: f.date, value: f.predictedQuantity, predicted: true }));
  const allBars = [...pastBars, ...futureBars];

  // 가장 큰 값을 기준으로 막대 높이(%)를 정한다. 모두 0이면 1로 나눠서 0% 가 되게 한다
  const max = Math.max(1, ...allBars.map((b) => b.value));

  function renderBar(bar: Bar) {
    return (
      <div key={bar.date} className="group relative flex h-full flex-1 flex-col justify-end">
        {/* 마우스를 올렸을 때 보이는 말풍선 */}
        <div className="pointer-events-none absolute -top-2 left-1/2 z-10 hidden -translate-x-1/2 whitespace-nowrap rounded bg-gray-900 px-2 py-1 text-xs text-white group-hover:block">
          {shortDate(bar.date)} · {bar.predicted ? "예측 " : "판매 "}
          {oneDecimal(bar.value)}개
        </div>
        {/* 막대 */}
        <div
          className={`rounded-t ${bar.predicted ? "bg-blue-500 group-hover:bg-blue-700" : "bg-gray-300 group-hover:bg-gray-500"}`}
          style={{ height: `${(bar.value / max) * 100}%` }}
        />
      </div>
    );
  }

  // x축 날짜: 너무 빽빽하지 않게 7일마다 하나씩
  function renderLabel(bar: Bar, index: number) {
    return (
      <p key={bar.date} className="flex-1 text-center text-[10px] text-gray-500">
        {index % 7 === 0 ? shortDate(bar.date) : ""}
      </p>
    );
  }

  return (
    <div>
      {/* 범례 */}
      <div className="mb-6 flex flex-wrap gap-4 text-xs text-gray-600">
        <span className="flex items-center gap-1">
          <span className="inline-block h-3 w-3 rounded-sm bg-gray-300" /> 실제 판매 (최근 {sales.length}일)
        </span>
        <span className="flex items-center gap-1">
          <span className="inline-block h-3 w-3 rounded-sm bg-blue-500" /> 예측 (앞으로 {forecast.length}일)
        </span>
        <span className="flex items-center gap-1">
          <span className="inline-block h-3 w-0.5 bg-red-500" /> 오늘
        </span>
      </div>

      <div className="overflow-x-auto">
        <div className="min-w-[560px]">
          <div className="flex h-48 items-end gap-px border-b border-gray-300">
            {pastBars.map(renderBar)}
            {/* 오늘 세로선 (실제 판매 | 예측 경계) */}
            {futureBars.length > 0 && (
              <div className="relative h-full w-0.5 shrink-0 bg-red-500">
                <span className="absolute -top-5 left-1/2 -translate-x-1/2 whitespace-nowrap text-xs font-semibold text-red-600">
                  오늘
                </span>
              </div>
            )}
            {futureBars.map(renderBar)}
          </div>

          {/* x축 날짜 (세로선 자리만큼 빈칸을 맞춘다) */}
          <div className="mt-2 flex gap-px">
            {pastBars.map((bar, i) => renderLabel(bar, i))}
            {futureBars.length > 0 && <div className="w-0.5 shrink-0" />}
            {futureBars.map((bar, i) => renderLabel(bar, i))}
          </div>
        </div>
      </div>
    </div>
  );
}
