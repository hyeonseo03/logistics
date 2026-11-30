"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import Countdown from "@/components/home/Countdown";
import ProductCard from "@/components/product/ProductCard";
import { getHomeSections } from "@/lib/api";
import type { HomeSections as Sections, ProductWithStock } from "@/types/product";

// 홈 상품 섹션 4개: 오늘의 특가 · 지금 많이 팔리는 상품 · 세일 · 신상품 (GET /api/products/home)
export default function HomeSections() {
  const [sections, setSections] = useState<Sections | null>(null);
  const [error, setError] = useState("");

  useEffect(() => {
    getHomeSections()
      .then(setSections)
      .catch((err) => setError(err instanceof Error ? err.message : "상품을 불러오지 못했습니다."));
  }, []);

  if (error) {
    return <p className="rounded border border-red-200 bg-red-50 p-4 text-center text-red-700">{error}</p>;
  }
  if (!sections) {
    return <p className="py-16 text-center text-gray-400">상품을 불러오는 중...</p>;
  }

  return (
    <div className="flex flex-col gap-14">
      {/* 오늘의 특가: 마감 시간 + 큰 카드 4개 */}
      {sections.deals.length > 0 && (
        <section id="deals" className="scroll-mt-32 rounded-2xl bg-red-50 p-5 sm:p-8">
          <div className="flex flex-wrap items-end justify-between gap-2">
            <div>
              <h2 className="text-2xl font-bold">🔥 오늘의 특가</h2>
              <p className="mt-1 text-sm text-gray-600">24시간 한정 특가, 오늘 자정까지만!</p>
            </div>
            <p className="rounded-full bg-white px-4 py-1.5 text-red-600 shadow-sm">
              ⏰ 남은 시간 <Countdown />
            </p>
          </div>
          <ProductGrid products={sections.deals} />
        </section>
      )}

      <Section title="지금 많이 팔리는 상품" description="최근 7일 동안 가장 많이 주문된 상품이에요" moreHref="/products?sort=BEST">
        <ProductGrid products={sections.best} ranked />
      </Section>

      <Section title="놓치면 아쉬운 세일" description="지금 할인 중인 상품만 모았어요" moreHref="/products?sale=1">
        <ProductGrid products={sections.sale} />
      </Section>

      <Section title="새로 들어온 상품" description="이번 주에 새로 입고됐어요" moreHref="/products?sort=NEWEST">
        <ProductGrid products={sections.newest} />
      </Section>
    </div>
  );
}

function Section({
  title,
  description,
  moreHref,
  children,
}: {
  title: string;
  description: string;
  moreHref: string;
  children: React.ReactNode;
}) {
  return (
    <section>
      <div className="flex items-end justify-between gap-2">
        <div>
          <h2 className="text-2xl font-bold">{title}</h2>
          <p className="mt-1 text-sm text-gray-500">{description}</p>
        </div>
        <Link href={moreHref} className="shrink-0 text-sm text-gray-500 hover:text-blue-600">
          전체보기 ›
        </Link>
      </div>
      {children}
    </section>
  );
}

function ProductGrid({ products, ranked = false }: { products: ProductWithStock[]; ranked?: boolean }) {
  if (products.length === 0) {
    return <p className="mt-6 text-sm text-gray-400">아직 상품이 없어요.</p>;
  }
  return (
    <div className="mt-6 grid grid-cols-2 gap-x-4 gap-y-8 md:grid-cols-4">
      {products.map((product, index) => (
        <ProductCard key={product.id} product={product} rank={ranked ? index + 1 : undefined} />
      ))}
    </div>
  );
}
