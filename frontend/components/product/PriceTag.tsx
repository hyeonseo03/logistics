import { formatPrice } from "@/lib/format";

// 가격 표시: 할인 중이면 [할인율%(빨강) 판매가] + 아래에 취소선 정가, 아니면 판매가만
// size: 카드(sm) / 상세(lg)
export default function PriceTag({
  price,
  salePrice,
  discountRate,
  size = "sm",
}: {
  price: number;
  salePrice: number;
  discountRate: number;
  size?: "sm" | "lg";
}) {
  const big = size === "lg";
  return (
    <div>
      <p className={`flex items-baseline gap-1.5 font-bold ${big ? "text-2xl" : "text-base"}`}>
        {discountRate > 0 && <span className="text-red-500">{discountRate}%</span>}
        <span>{formatPrice(salePrice)}</span>
      </p>
      {discountRate > 0 && (
        <p className={`text-gray-400 line-through ${big ? "text-sm" : "text-xs"}`}>{formatPrice(price)}</p>
      )}
    </div>
  );
}
