"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import CategoryIcon from "@/components/product/CategoryIcon";
import { getCategories } from "@/lib/api";
import type { Category } from "@/types/product";

// 헤더의 "☰ 카테고리" 버튼: 누르거나 마우스를 올리면 전체 카테고리 목록이 펼쳐진다
export default function CategoryMenu() {
  const [open, setOpen] = useState(false);
  const [categories, setCategories] = useState<Category[]>([]);

  useEffect(() => {
    getCategories()
      .then(setCategories)
      .catch(() => setCategories([]));
  }, []);

  return (
    <div className="relative" onMouseEnter={() => setOpen(true)} onMouseLeave={() => setOpen(false)}>
      <button
        type="button"
        onClick={() => setOpen(!open)}
        aria-expanded={open}
        className="flex items-center gap-2 py-3 font-semibold hover:text-blue-600"
      >
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" className="h-5 w-5" aria-hidden="true">
          <path d="M4 6h16M4 12h16M4 18h16" />
        </svg>
        카테고리
      </button>

      {open && categories.length > 0 && (
        <div className="absolute left-0 top-full z-30 w-[min(92vw,40rem)] rounded-lg border bg-white p-3 shadow-xl">
          <ul className="grid grid-cols-2 gap-1 sm:grid-cols-3">
            {categories.map((category) => (
              <li key={category.id}>
                <Link
                  href={`/products?categoryId=${category.id}`}
                  onClick={() => setOpen(false)}
                  className="flex items-center gap-2 rounded px-2 py-2 text-sm hover:bg-blue-50 hover:text-blue-700"
                >
                  <CategoryIcon categoryName={category.name} className="text-lg" />
                  {category.name}
                </Link>
              </li>
            ))}
          </ul>
        </div>
      )}
    </div>
  );
}
