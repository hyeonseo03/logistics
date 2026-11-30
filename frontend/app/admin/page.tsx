import AdminTabs, { currentTab } from "@/components/admin/AdminTabs";
import AnalyticsPanel from "@/components/admin/panels/AnalyticsPanel";
import DashboardPanel from "@/components/admin/panels/DashboardPanel";
import UsersPanel from "@/components/admin/panels/UsersPanel";

const tabs = [
  { key: "summary", label: "요약" },
  { key: "analytics", label: "매출·통계" },
  { key: "users", label: "회원" },
];

// 관리자 대시보드: [요약] 오늘 주문·매출·품절 위험 / [매출·통계] 14일 매출·카테고리·인기 상품 / [회원] 회원 목록
export default async function AdminDashboardPage({ searchParams }: { searchParams: Promise<{ tab?: string }> }) {
  const tab = currentTab(tabs, (await searchParams).tab);
  return (
    <>
      <AdminTabs basePath="/admin" tabs={tabs} current={tab} />
      {tab === "summary" && <DashboardPanel />}
      {tab === "analytics" && <AnalyticsPanel />}
      {tab === "users" && <UsersPanel />}
    </>
  );
}
