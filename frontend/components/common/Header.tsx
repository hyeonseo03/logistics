import Link from "next/link";
import CategoryMenu from "@/components/common/CategoryMenu";
import SearchBox from "@/components/common/SearchBox";
import UserMenu from "@/components/common/UserMenu";
import CartCount from "@/components/order/CartCount";

// 아래 줄 메뉴: 상품 목록을 조건별로 바로 보여준다
const shopMenus = [
  { href: "/products?sort=NEWEST", label: "신상품" },
  { href: "/products?sort=BEST", label: "베스트" },
  { href: "/products?sale=1", label: "세일" },
  { href: "/#deals", label: "오늘의 특가" },
];

// 소비자 화면 상단
// 1줄: [로고] [검색창] [배송조회 · MY · 장바구니] / 맨 위 작은 줄: 로그인·회원가입
// 2줄: [☰ 카테고리] [신상품 · 베스트 · 세일 · 오늘의 특가] ... [AI 도우미]
export default function Header() {
  return (
    <header className="sticky top-0 z-20 border-b bg-white">
      {/* 맨 위: 로그인 · 회원가입 */}
      <div className="mx-auto flex max-w-6xl justify-end gap-2 px-4 pt-2 text-xs sm:px-6">
        <UserMenu />
      </div>

      {/* 1줄: 로고 + 검색 + 아이콘 메뉴 */}
      <div className="mx-auto flex max-w-6xl flex-wrap items-center gap-x-6 gap-y-3 px-4 py-3 sm:px-6">
        <Link href="/" className="text-2xl font-extrabold tracking-tight text-blue-700">
          LOGISTICS
        </Link>
        <div className="order-last w-full md:order-none md:max-w-md md:flex-1">
          <SearchBox />
        </div>
        <nav className="ml-auto flex items-center gap-4 text-sm">
          <Link href="/mypage/shipments" className="hover:text-blue-600">
            배송조회
          </Link>
          <Link href="/mypage" className="hover:text-blue-600">
            MY
          </Link>
          <Link href="/cart" className="flex items-center font-semibold hover:text-blue-600">
            장바구니
            <CartCount />
          </Link>
        </nav>
      </div>

      {/* 2줄: 카테고리 + 쇼핑 메뉴 */}
      <div className="mx-auto flex max-w-6xl items-center gap-6 px-4 text-sm sm:px-6">
        <CategoryMenu />
        <nav className="flex min-w-0 flex-1 gap-5 overflow-x-auto font-semibold">
          {shopMenus.map((menu) => (
            <Link key={menu.href} href={menu.href} className="shrink-0 whitespace-nowrap py-3 hover:text-blue-600">
              {menu.label}
            </Link>
          ))}
        </nav>
        <Link href="/ai" className="hidden shrink-0 rounded-full bg-blue-50 px-3 py-1 text-blue-700 hover:bg-blue-100 sm:block">
          AI 도우미
        </Link>
      </div>
    </header>
  );
}
