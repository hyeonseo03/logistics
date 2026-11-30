import AdminTabs, { currentTab } from "@/components/admin/AdminTabs";
import OrdersPanel from "@/components/admin/panels/OrdersPanel";
import ShipmentsPanel from "@/components/admin/panels/ShipmentsPanel";

const tabs = [
  { key: "orders", label: "주문" },
  { key: "shipments", label: "배송" },
];

// 주문·배송: [주문] 상태 변경 / [배송] 배송 현황·지연
export default async function AdminOrdersPage({ searchParams }: { searchParams: Promise<{ tab?: string }> }) {
  const tab = currentTab(tabs, (await searchParams).tab);
  return (
    <>
      <AdminTabs basePath="/admin/orders" tabs={tabs} current={tab} />
      {tab === "orders" && <OrdersPanel />}
      {tab === "shipments" && <ShipmentsPanel />}
    </>
  );
}
