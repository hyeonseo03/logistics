import Link from "next/link";
import HomeCategories from "@/components/home/HomeCategories";
import HomeSections from "@/components/home/HomeSections";
import TrackingQuickForm from "@/components/home/TrackingQuickForm";

// LOGISTICS 서비스 특징 (홈 맨 아래 작은 띠)
const features = [
  { emoji: "↩️", title: "단계별 취소·회수", description: "출고 전엔 바로 취소, 출고 후엔 회수 후 환불" },
  { emoji: "📦", title: "정확한 재고", description: "마지막 1개에 100명이 몰려도 1명만 주문 성공" },
  { emoji: "⏱️", title: "도착 시간 예측", description: "센터 → 고속도로 → 캠프 → 집 앞 구간별 계산" },
];

// 홈: 배너 → 카테고리 → 오늘의 특가 → 지금 많이 팔리는 상품 → 세일 → 신상품 → 서비스 특징 · 배송조회 · AI 도우미
export default function HomePage() {
  return (
    <div className="flex flex-col gap-12 px-4 pb-16 pt-6 sm:px-6">
      {/* 1) 배너 */}
      <section className="relative overflow-hidden rounded-2xl bg-gradient-to-r from-blue-700 to-sky-500 px-6 py-10 text-white sm:px-12 sm:py-14">
        <span className="absolute -right-10 -top-10 h-56 w-56 rounded-full bg-white/10" aria-hidden="true" />
        <span className="absolute -bottom-16 right-1/4 h-44 w-44 rounded-full bg-white/10" aria-hidden="true" />
        <div className="relative max-w-xl">
          <p className="text-sm font-semibold text-sky-100">오늘 주문하면 내일 도착 · 출고 전엔 언제든 취소</p>
          <h1 className="mt-3 text-3xl font-extrabold leading-tight sm:text-4xl">
            장보기부터 생활용품까지
            <br />
            오늘의 특가 최대 40%
          </h1>
          <div className="mt-7 flex flex-wrap gap-3">
            <Link href="/#deals" className="rounded-full bg-white px-5 py-2.5 font-semibold text-blue-700 shadow hover:bg-blue-50">
              특가 보러가기
            </Link>
            <Link href="/products?sale=1" className="rounded-full border border-white/70 px-5 py-2.5 font-semibold hover:bg-white/10">
              세일 상품 전체
            </Link>
          </div>
        </div>
      </section>

      {/* 2) 카테고리 */}
      <section>
        <HomeCategories />
      </section>

      {/* 3) 상품 섹션 (특가 · 베스트 · 세일 · 신상품) */}
      <HomeSections />

      {/* 4) 서비스 특징 */}
      <section className="grid gap-3 rounded-2xl bg-gray-50 p-5 sm:grid-cols-3 sm:p-6">
        {features.map((feature) => (
          <div key={feature.title} className="flex items-start gap-3">
            <span className="text-2xl" aria-hidden="true">
              {feature.emoji}
            </span>
            <div>
              <p className="font-semibold">{feature.title}</p>
              <p className="text-sm text-gray-500">{feature.description}</p>
            </div>
          </div>
        ))}
      </section>

      {/* 5) 배송 조회 + AI 도우미 */}
      <section className="grid gap-4 md:grid-cols-2">
        <div className="rounded-xl border bg-white p-6">
          <h2 className="text-lg font-bold">배송 조회</h2>
          <p className="mt-1 text-sm text-gray-500">주문 번호로 지금 어디쯤인지, 몇 시쯤 도착할지 확인하세요.</p>
          <div className="mt-4">
            <TrackingQuickForm />
          </div>
        </div>
        <Link href="/ai" className="group flex flex-col justify-between rounded-xl bg-blue-50 p-6 hover:shadow-md">
          <div>
            <h2 className="text-lg font-bold">AI 도우미에게 물어보기</h2>
            <p className="mt-1 text-sm text-gray-600">
              &quot;내 주문 어디쯤이야?&quot;, &quot;언제 도착해?&quot;, &quot;지금 취소하면 어떻게 돼?&quot;
            </p>
          </div>
          <span className="mt-4 inline-flex items-center gap-1 font-semibold text-blue-700">
            AI 도우미 열기 <span className="transition group-hover:translate-x-1">→</span>
          </span>
        </Link>
      </section>
    </div>
  );
}
