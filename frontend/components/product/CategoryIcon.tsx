// 카테고리별 색과 아이콘 (상품 이미지 일러스트, 홈 카테고리 바로가기에서 같이 쓴다)

interface CategoryStyle {
  background: string; // 배경 (연한 그라데이션)
  color: string; // 아이콘·글자 색
  icon: React.ReactNode; // 24x24 선 아이콘 (svg 안에 들어갈 path)
}

const categoryStyles: Record<string, CategoryStyle> = {
  식품: {
    background: "bg-gradient-to-br from-green-50 to-green-100",
    color: "text-green-600",
    icon: (
      <>
        <path d="M12 7c-1.5-1.5-5-1.6-6 1.4-1 3 .5 8 3 9.6 1.2.8 2 .3 3 .3s1.8.5 3-.3c2.5-1.6 4-6.6 3-9.6-1-3-4.5-2.9-6-1.4z" />
        <path d="M12 7c0-2 1-3.5 3-4" />
      </>
    ),
  },
  생활용품: {
    background: "bg-gradient-to-br from-sky-50 to-sky-100",
    color: "text-sky-600",
    icon: (
      <>
        <path d="M3 11l9-7 9 7" />
        <path d="M5 10v10h14V10" />
        <path d="M10 20v-6h4v6" />
      </>
    ),
  },
  전자기기: {
    background: "bg-gradient-to-br from-indigo-50 to-indigo-100",
    color: "text-indigo-600",
    icon: (
      <>
        <path d="M4 15v-3a8 8 0 0 1 16 0v3" />
        <rect x="3" y="14" width="4" height="6" rx="1.5" />
        <rect x="17" y="14" width="4" height="6" rx="1.5" />
      </>
    ),
  },
  패션: {
    background: "bg-gradient-to-br from-pink-50 to-pink-100",
    color: "text-pink-600",
    icon: <path d="M8 3l-5 3 2 4 2-1v12h10V9l2 1 2-4-5-3c-.5 1.5-2 2.5-4 2.5S8.5 4.5 8 3z" />,
  },
  // 잎
  신선식품: {
    background: "bg-gradient-to-br from-lime-50 to-lime-100",
    color: "text-lime-600",
    icon: (
      <>
        <path d="M5 19c0-8 5-14 14-14 0 9-6 14-14 14z" />
        <path d="M5 19l8-8" />
      </>
    ),
  },
  // 프라이팬
  주방용품: {
    background: "bg-gradient-to-br from-orange-50 to-orange-100",
    color: "text-orange-600",
    icon: (
      <>
        <circle cx="9" cy="14" r="6" />
        <path d="M13.2 9.8L20 3" />
      </>
    ),
  },
  // 화장품 병 (패션이 분홍이라 자주색으로 구분)
  뷰티: {
    background: "bg-gradient-to-br from-fuchsia-50 to-fuchsia-100",
    color: "text-fuchsia-600",
    icon: (
      <>
        <rect x="7" y="10" width="10" height="11" rx="2" />
        <path d="M10 10V7h4v3" />
        <path d="M11 7V3h2v4" />
      </>
    ),
  },
  // 플러그
  가전: {
    background: "bg-gradient-to-br from-slate-50 to-slate-200",
    color: "text-slate-600",
    icon: (
      <>
        <path d="M9 3v5M15 3v5" />
        <path d="M6 8h12v3a6 6 0 0 1-12 0V8z" />
        <path d="M12 17v4" />
      </>
    ),
  },
  // 덤벨 (식품의 초록과 겹치지 않게 청록색)
  "스포츠·레저": {
    background: "bg-gradient-to-br from-teal-50 to-teal-100",
    color: "text-teal-600",
    icon: (
      <>
        <path d="M6.5 6.5v11M17.5 6.5v11" />
        <path d="M3.5 9v6M20.5 9v6" />
        <path d="M6.5 12h11" />
      </>
    ),
  },
  // 발바닥
  반려동물: {
    background: "bg-gradient-to-br from-amber-50 to-amber-100",
    color: "text-amber-600",
    icon: (
      <>
        <circle cx="6.5" cy="10.5" r="1.7" />
        <circle cx="10" cy="6.5" r="1.7" />
        <circle cx="14" cy="6.5" r="1.7" />
        <circle cx="17.5" cy="10.5" r="1.7" />
        <path d="M12 12c-2.5 0-5 2.8-5 5.2 0 1.5 1.2 2.5 2.6 2.2 1-.2 1.6-.7 2.4-.7s1.4.5 2.4.7c1.4.3 2.6-.7 2.6-2.2 0-2.4-2.5-5.2-5-5.2z" />
      </>
    ),
  },
  // 연필
  "문구·오피스": {
    background: "bg-gradient-to-br from-violet-50 to-violet-100",
    color: "text-violet-600",
    icon: (
      <>
        <path d="M4 20l1-4L16 5l3 3L8 19l-4 1z" />
        <path d="M14 7l3 3" />
      </>
    ),
  },
};

// 모르는 카테고리일 때 (상자 아이콘)
const defaultStyle: CategoryStyle = {
  background: "bg-gradient-to-br from-gray-50 to-gray-100",
  color: "text-gray-500",
  icon: (
    <>
      <path d="M3 7l9-4 9 4-9 4-9-4z" />
      <path d="M3 7v10l9 4 9-4V7" />
      <path d="M12 11v10" />
    </>
  ),
};

export function getCategoryStyle(categoryName: string | undefined): CategoryStyle {
  return (categoryName && categoryStyles[categoryName]) || defaultStyle;
}

// 카테고리 아이콘 하나 (크기는 className 으로: 예 "h-8 w-8")
export default function CategoryIcon({ categoryName, className = "" }: { categoryName?: string; className?: string }) {
  return (
    <svg
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.5"
      strokeLinecap="round"
      strokeLinejoin="round"
      className={className}
      aria-hidden="true"
    >
      {getCategoryStyle(categoryName).icon}
    </svg>
  );
}
