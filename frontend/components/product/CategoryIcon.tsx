// 카테고리별 이모지와 배경색 (사진 없는 상품 일러스트, 홈·헤더 카테고리 메뉴에서 같이 쓴다)
// 카테고리 이름은 백엔드 DataInitializer 의 CATEGORIES 와 같다

interface CategoryStyle {
  emoji: string;
  background: string; // 연한 배경색
  color: string; // 글자 색
}

const categoryStyles: Record<string, CategoryStyle> = {
  "홀리데이 마켓": { emoji: "🎄", background: "bg-red-50", color: "text-red-700" },
  "프리미엄 셀렉션": { emoji: "💎", background: "bg-indigo-50", color: "text-indigo-700" },
  채소: { emoji: "🥦", background: "bg-green-50", color: "text-green-700" },
  "과일·견과·쌀": { emoji: "🍊", background: "bg-orange-50", color: "text-orange-700" },
  "수산·해산·건어물": { emoji: "🐟", background: "bg-sky-50", color: "text-sky-700" },
  "정육·가공육·달걀": { emoji: "🥩", background: "bg-rose-50", color: "text-rose-700" },
  "국·반찬·메인요리": { emoji: "🍲", background: "bg-amber-50", color: "text-amber-700" },
  "간편식·밀키트·샐러드": { emoji: "🥗", background: "bg-lime-50", color: "text-lime-700" },
  "면·양념·오일": { emoji: "🍝", background: "bg-yellow-50", color: "text-yellow-700" },
  "생수·음료": { emoji: "🥤", background: "bg-cyan-50", color: "text-cyan-700" },
  "커피·차": { emoji: "☕", background: "bg-stone-100", color: "text-stone-700" },
  "간식·과자·떡": { emoji: "🍪", background: "bg-orange-50", color: "text-orange-700" },
  베이커리: { emoji: "🥐", background: "bg-amber-50", color: "text-amber-700" },
  유제품: { emoji: "🥛", background: "bg-blue-50", color: "text-blue-700" },
  "와인·위스키·데낄라": { emoji: "🍷", background: "bg-purple-50", color: "text-purple-700" },
  전통주: { emoji: "🍶", background: "bg-teal-50", color: "text-teal-700" },
  패션의류: { emoji: "👕", background: "bg-slate-100", color: "text-slate-700" },
  패션잡화: { emoji: "👜", background: "bg-pink-50", color: "text-pink-700" },
  "레저·홈언더웨어": { emoji: "🧦", background: "bg-violet-50", color: "text-violet-700" },
  키즈웨어: { emoji: "🧒", background: "bg-yellow-50", color: "text-yellow-700" },
  주방용품: { emoji: "🍳", background: "bg-zinc-100", color: "text-zinc-700" },
  "생활용품·리빙": { emoji: "🧻", background: "bg-sky-50", color: "text-sky-700" },
  가전제품: { emoji: "🔌", background: "bg-indigo-50", color: "text-indigo-700" },
  "가구·인테리어": { emoji: "🛋️", background: "bg-amber-50", color: "text-amber-800" },
  유아동: { emoji: "🧸", background: "bg-pink-50", color: "text-pink-700" },
  반려동물: { emoji: "🐶", background: "bg-orange-50", color: "text-orange-700" },
  "스포츠·레져·캠핑": { emoji: "⛺", background: "bg-emerald-50", color: "text-emerald-700" },
  "스킨케어·메이크업": { emoji: "💄", background: "bg-rose-50", color: "text-rose-700" },
  "헤어·바디·구강": { emoji: "🧴", background: "bg-teal-50", color: "text-teal-700" },
  럭셔리뷰티: { emoji: "✨", background: "bg-fuchsia-50", color: "text-fuchsia-700" },
  상품권: { emoji: "🎁", background: "bg-red-50", color: "text-red-700" },
};

const defaultStyle: CategoryStyle = { emoji: "🛒", background: "bg-gray-100", color: "text-gray-700" };

export function getCategoryStyle(categoryName: string | undefined): CategoryStyle {
  return (categoryName && categoryStyles[categoryName]) || defaultStyle;
}

// 카테고리 이모지 하나 (크기는 글자 크기 className 으로: 예 "text-3xl")
export default function CategoryIcon({ categoryName, className = "" }: { categoryName?: string; className?: string }) {
  return (
    <span className={`leading-none ${className}`} aria-hidden="true">
      {getCategoryStyle(categoryName).emoji}
    </span>
  );
}
