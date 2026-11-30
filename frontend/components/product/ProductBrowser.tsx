"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import FilterButton from "@/components/common/FilterButton";
import ProductCard from "@/components/product/ProductCard";
import { getCategories, getProducts } from "@/lib/api";
import type { Category, ProductSort, ProductWithStock } from "@/types/product";

const sortOptions: { value: ProductSort; label: string }[] = [
  { value: "NEWEST", label: "신상품순" },
  { value: "BEST", label: "판매량순" },
  { value: "DISCOUNT", label: "혜택순" },
  { value: "PRICE_ASC", label: "낮은 가격순" },
  { value: "PRICE_DESC", label: "높은 가격순" },
];

// 상품 목록 화면 (카테고리 필터 + 세일만 보기 + 정렬). 검색은 헤더 검색창에서 한다
// 처음 조건은 주소(?categoryId= ?keyword= ?sort= ?sale=1)에서 받는다
export default function ProductBrowser({
  initialCategoryId,
  initialKeyword,
  initialSort,
  initialSaleOnly,
}: {
  initialCategoryId?: number;
  initialKeyword: string;
  initialSort: ProductSort;
  initialSaleOnly: boolean;
}) {
  const [categories, setCategories] = useState<Category[]>([]);
  const [products, setProducts] = useState<ProductWithStock[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(""); // 상품을 못 불러왔을 때 보여줄 안내 (예: 백엔드 서버가 꺼져 있음)

  const keyword = initialKeyword; // 검색어는 헤더 검색창 → 주소로만 바뀐다
  const [categoryId, setCategoryId] = useState<number | undefined>(initialCategoryId);
  const [sort, setSort] = useState<ProductSort>(initialSort);
  const [saleOnly, setSaleOnly] = useState(initialSaleOnly);

  // 카테고리 목록은 처음 한 번만 불러온다
  useEffect(() => {
    getCategories()
      .then(setCategories)
      .catch(() => setCategories([])); // 카테고리를 못 불러와도 상품 목록 에러 안내가 함께 보인다
  }, []);

  // 조건이 바뀔 때마다 상품 목록을 다시 불러온다 (오래된 요청의 결과는 무시)
  useEffect(() => {
    let ignore = false;
    getProducts({ keyword, categoryId, sort, saleOnly })
      .then((data) => {
        if (!ignore) {
          setProducts(data);
          setError("");
          setLoading(false);
        }
      })
      .catch((err) => {
        if (!ignore) {
          setError(err instanceof Error ? err.message : "상품을 불러오지 못했습니다.");
          setLoading(false);
        }
      });
    return () => {
      ignore = true;
    };
  }, [keyword, categoryId, sort, saleOnly]);

  function handleCategory(id: number | undefined) {
    if (id === categoryId) return;
    setLoading(true);
    setCategoryId(id);
  }

  function handleSort(value: ProductSort) {
    setLoading(true);
    setSort(value);
  }

  function handleSaleOnly(checked: boolean) {
    setLoading(true);
    setSaleOnly(checked);
  }

  // 제목: 검색 > 세일 > 베스트 > 카테고리 > 전체
  const categoryName = categories.find((c) => c.id === categoryId)?.name;
  const title = keyword
    ? `'${keyword}' 검색 결과`
    : saleOnly && !categoryName
      ? "세일"
      : sort === "BEST" && !categoryName
        ? "베스트"
        : (categoryName ?? "전체 상품");

  return (
    <div className="p-4 sm:p-8">
      <h1 className="text-center text-2xl font-bold">{title}</h1>
      {keyword && (
        <p className="mt-2 text-center text-sm">
          <Link href="/products" className="text-gray-500 underline hover:text-blue-600">
            검색어 지우기
          </Link>
        </p>
      )}

      {/* 카테고리 (가로로 밀어서 본다. min-w-0: 줄이 화면 밖으로 넘치지 않게) */}
      <div className="mt-6 flex min-w-0 gap-2 overflow-x-auto pb-2">
        <FilterButton label="전체" active={categoryId === undefined} onClick={() => handleCategory(undefined)} />
        {categories.map((category) => (
          <FilterButton
            key={category.id}
            label={category.name}
            active={categoryId === category.id}
            onClick={() => handleCategory(category.id)}
          />
        ))}
      </div>

      {/* 개수 · 세일만 보기 · 정렬 */}
      <div className="mt-4 flex flex-wrap items-center justify-between gap-3 border-b pb-3 text-sm">
        <p className="text-gray-500">총 {loading ? "-" : products.length}개</p>
        <div className="flex flex-wrap items-center gap-3">
          <label className="flex items-center gap-1.5">
            <input type="checkbox" checked={saleOnly} onChange={(e) => handleSaleOnly(e.target.checked)} />
            세일 상품만
          </label>
          <div className="flex gap-2 text-gray-500">
            {sortOptions.map((option) => (
              <button
                key={option.value}
                type="button"
                onClick={() => handleSort(option.value)}
                className={sort === option.value ? "font-semibold text-gray-900" : "hover:text-gray-900"}
              >
                {option.label}
              </button>
            ))}
          </div>
        </div>
      </div>

      {/* 상품 목록 */}
      {loading ? (
        <p className="mt-10 text-center text-gray-500">불러오는 중...</p>
      ) : error ? (
        <p className="mt-10 rounded border border-red-200 bg-red-50 p-4 text-center text-red-700">{error}</p>
      ) : products.length === 0 ? (
        <p className="mt-10 text-center text-gray-500">조건에 맞는 상품이 없습니다.</p>
      ) : (
        <div className="mt-6 grid grid-cols-2 gap-x-4 gap-y-8 md:grid-cols-3 lg:grid-cols-4">
          {products.map((product, index) => (
            <ProductCard key={product.id} product={product} rank={sort === "BEST" ? index + 1 : undefined} />
          ))}
        </div>
      )}
    </div>
  );
}
