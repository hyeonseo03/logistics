"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import CategoryIcon, { getCategoryStyle } from "@/components/product/CategoryIcon";
import { getCategories } from "@/lib/api";
import type { Category } from "@/types/product";

// 휴대폰: 가로 스크롤 한 줄 (snap: 손을 떼면 칸에 맞춰 멈춘다) / PC: 6칸 그리드
const listClass =
  "-mx-4 flex snap-x gap-3 overflow-x-auto px-4 pb-2 sm:mx-0 sm:grid sm:grid-cols-6 sm:gap-4 sm:overflow-visible sm:px-0 sm:pb-0";
// 휴대폰에서는 칸 너비를 고정해서 다음 칸이 살짝 보이게 한다 (밀어서 더 볼 수 있다는 힌트)
const itemSizeClass = "h-24 w-24 shrink-0 snap-start sm:h-28 sm:w-auto";

// 홈: 카테고리 바로가기 (누르면 그 카테고리를 골라 둔 상품 목록으로)
// 카테고리가 11개라서 휴대폰에서는 가로로 밀어 보는 한 줄, PC(sm 이상)에서는 6칸 그리드 2줄로 보여준다
export default function HomeCategories() {
  const [categories, setCategories] = useState<Category[] | null>(null);

  useEffect(() => {
    getCategories()
      .then(setCategories)
      .catch(() => setCategories([]));
  }, []);

  if (categories === null) {
    // 불러오는 동안 같은 크기의 빈 카드를 보여준다 (화면이 덜컹거리지 않게)
    return (
      <div className={listClass}>
        {Array.from({ length: 6 }, (_, n) => (
          <div key={n} className={`${itemSizeClass} animate-pulse rounded-xl bg-gray-100`} />
        ))}
      </div>
    );
  }

  if (categories.length === 0) {
    return (
      <Link href="/products" className="text-blue-600 underline">
        전체 상품 보기
      </Link>
    );
  }

  return (
    <div className={listClass}>
      {categories.map((category) => {
        const style = getCategoryStyle(category.name);
        return (
          <Link
            key={category.id}
            href={`/products?categoryId=${category.id}`}
            className={`group flex ${itemSizeClass} flex-col items-center justify-center gap-2 rounded-xl px-1 ${style.background} ${style.color} transition hover:-translate-y-0.5 hover:shadow-md`}
          >
            <CategoryIcon categoryName={category.name} className="h-9 w-9 transition group-hover:scale-110 sm:h-10 sm:w-10" />
            <span className="whitespace-nowrap text-sm font-semibold">{category.name}</span>
          </Link>
        );
      })}
    </div>
  );
}
