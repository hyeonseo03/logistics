import ProductBrowser from "@/components/product/ProductBrowser";
import type { ProductSort } from "@/types/product";

const sorts: ProductSort[] = ["NEWEST", "BEST", "DISCOUNT", "PRICE_ASC", "PRICE_DESC"];

// 상품 목록. 주소로 조건을 받아 그 상태로 시작한다
//   /products?categoryId=3   카테고리
//   /products?keyword=사과    검색 (헤더 검색창)
//   /products?sort=BEST      많이 팔린 순 (헤더 "베스트")
//   /products?sale=1         세일 상품만 (헤더 "세일")
// (Next.js 16 에서는 searchParams 를 await 해서 꺼낸다)
export default async function ProductsPage({
  searchParams,
}: {
  searchParams: Promise<{ categoryId?: string; keyword?: string; sort?: string; sale?: string }>;
}) {
  const { categoryId, keyword, sort, sale } = await searchParams;
  const initialSort = sorts.includes(sort as ProductSort) ? (sort as ProductSort) : undefined;

  // key: 주소의 조건이 바뀌면 (예: 헤더에서 "세일" 클릭) 화면 상태를 새로 시작한다
  return (
    <ProductBrowser
      key={[categoryId, keyword, sort, sale].join("|")}
      initialCategoryId={categoryId ? Number(categoryId) || undefined : undefined}
      initialKeyword={keyword ?? ""}
      initialSort={initialSort ?? (sale ? "DISCOUNT" : "NEWEST")}
      initialSaleOnly={sale === "1"}
    />
  );
}
