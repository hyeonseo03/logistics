// AI 수요 예측 (백엔드 forecast/dto 와 같은 모양, docs/AI_FORECAST.md)

// 품절 위험 상태: 위험(7일 안 품절) / 주의(14일 안 품절) / 여유
export type ForecastStatus = "DANGER" | "WARNING" | "SAFE";

// 상품 하나의 예측 요약 (표의 한 줄)
export interface ForecastSummary {
  productId: number;
  productName: string;
  imageUrl: string | null;
  availableStock: number; // 판매 가능 재고 (모든 센터 합)
  forecast7Days: number; // 앞으로 7일 예상 판매 (소수)
  forecast14Days: number; // 앞으로 14일 예상 판매 (소수)
  stockoutDate: string | null; // 품절 예상일 "2026-12-06" (14일 안에 품절 안 되면 null)
  daysUntilStockout: number | null; // 기준일로부터 며칠 뒤 (0 = 기준일 당일)
  reorderQuantity: number; // 보충 추천 수량 (정수)
  status: ForecastStatus;
}

// GET /api/admin/forecasts (예측이 없으면 baseDate = null, items = [])
export interface ForecastList {
  baseDate: string | null;
  modelName: string | null;
  items: ForecastSummary[];
}

export interface DailyForecast {
  date: string;
  predictedQuantity: number;
}

export interface DailySales {
  date: string;
  quantity: number;
}

// GET /api/admin/forecasts/{productId} = 요약 + 14일 예측 + 최근 28일 실제 판매
// 이 상품의 예측이 없으면 daily = [], status = null
export interface ForecastDetail extends Omit<ForecastSummary, "status"> {
  baseDate: string | null;
  modelName: string | null;
  status: ForecastStatus | null;
  daily: DailyForecast[];
  recentSales: DailySales[];
}

// POST /api/admin/forecasts/run
export interface ForecastRunResult {
  baseDate: string;
  rows: number;
}
