import Link from "next/link";
import PriceTag from "@/components/product/PriceTag";
import ProductImage from "@/components/product/ProductImage";
import StockBadge from "@/components/product/StockBadge";
import type { ProductWithStock } from "@/types/product";

// 상품 카드 (홈 섹션·상품 목록 공통)
// rank: "지금 많이 팔리는 상품"처럼 순위를 사진 왼쪽 위에 보여줄 때
export default function ProductCard({ product, rank }: { product: ProductWithStock; rank?: number }) {
  const soldOut = product.stockStatus === "SOLD_OUT";
  return (
    <Link href={`/products/${product.id}`} className="group block">
      <div className="relative overflow-hidden rounded-lg">
        <ProductImage
          imageUrl={product.imageUrl}
          name={product.name}
          categoryName={product.categoryName}
          className="transition duration-300 group-hover:scale-105"
        />
        {rank !== undefined && (
          <span className="absolute left-0 top-0 flex h-8 w-8 items-center justify-center rounded-br-lg bg-gray-900/80 text-sm font-bold text-white">
            {rank}
          </span>
        )}
        {soldOut && (
          <span className="absolute inset-0 flex items-center justify-center bg-black/40 text-lg font-bold text-white">
            품절
          </span>
        )}
      </div>

      <p className="mt-3 line-clamp-2 text-sm text-gray-800">{product.name}</p>
      <div className="mt-1">
        <PriceTag price={product.price} salePrice={product.salePrice} discountRate={product.discountRate} />
      </div>

      <div className="mt-2 flex flex-wrap gap-1 text-xs">
        {!soldOut && <StockBadge status={product.stockStatus} quantity={product.totalStock} />}
        {product.sameDayShipping && !soldOut && (
          <span className="rounded bg-blue-50 px-2 py-0.5 text-blue-700">당일 출고</span>
        )}
      </div>
    </Link>
  );
}
