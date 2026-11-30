"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import CategoryIcon, { getCategoryStyle } from "@/components/product/CategoryIcon";
import { getCategories } from "@/lib/api";
import type { Category } from "@/types/product";

// 홈: 카테고리 바로가기 (동그란 아이콘 + 이름). 누르면 그 카테고리 상품 목록으로
// 휴대폰 5칸 / 태블릿 8칸 / PC 11칸 그리드
export default function HomeCategories() {
  const [categories, setCategories] = useState<Category[] | null>(null);

  useEffect(() => {
    getCategories()
      .then(setCategories)
      .catch(() => setCategories([]));
  }, []);

  if (categories === null) {
    return <div className="h-48 animate-pulse rounded-xl bg-gray-100" />;
  }
  if (categories.length === 0) {
    return (
      <Link href="/products" className="text-blue-600 underline">
        전체 상품 보기
      </Link>
    );
  }

  return (
    <ul className="grid grid-cols-5 gap-x-2 gap-y-5 sm:grid-cols-8 lg:grid-cols-11">
      {categories.map((category) => {
        const style = getCategoryStyle(category.name);
        return (
          <li key={category.id}>
            <Link href={`/products?categoryId=${category.id}`} className="group flex flex-col items-center gap-1.5 text-center">
              <span
                className={`flex h-14 w-14 items-center justify-center rounded-full ${style.background} transition group-hover:-translate-y-0.5 group-hover:shadow-md`}
              >
                <CategoryIcon categoryName={category.name} className="text-2xl" />
              </span>
              <span className="line-clamp-2 text-[11px] leading-tight text-gray-700 group-hover:text-blue-600 sm:text-xs">
                {category.name}
              </span>
            </Link>
          </li>
        );
      })}
    </ul>
  );
}
