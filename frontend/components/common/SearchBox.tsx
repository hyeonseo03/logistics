"use client";

import { useRouter } from "next/navigation";
import { useState } from "react";

// 헤더 검색창: 입력하고 엔터 → 상품 목록(/products?keyword=...)
export default function SearchBox() {
  const router = useRouter();
  const [keyword, setKeyword] = useState("");

  function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    const value = keyword.trim();
    router.push(value ? `/products?keyword=${encodeURIComponent(value)}` : "/products");
  }

  return (
    <form onSubmit={handleSubmit} className="flex w-full items-center rounded-full border-2 border-blue-600 bg-white pl-4 pr-1">
      <input
        value={keyword}
        onChange={(e) => setKeyword(e.target.value)}
        placeholder="검색어를 입력해 주세요"
        aria-label="상품 검색"
        className="min-w-0 flex-1 py-2 text-sm outline-none"
      />
      <button type="submit" className="rounded-full p-2 text-blue-600 hover:bg-blue-50" aria-label="검색">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" className="h-5 w-5" aria-hidden="true">
          <circle cx="11" cy="11" r="7" />
          <path d="M20 20l-3.5-3.5" />
        </svg>
      </button>
    </form>
  );
}
