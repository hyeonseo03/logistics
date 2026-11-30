import AdminTabs, { currentTab } from "@/components/admin/AdminTabs";
import InventoryPanel from "@/components/admin/panels/InventoryPanel";
import ProductsPanel from "@/components/admin/panels/ProductsPanel";

const tabs = [
  { key: "products", label: "상품" },
  { key: "inventory", label: "재고" },
];

// 상품·재고: [상품] 등록·수정·사진·할인 / [재고] 물류센터별 재고 조정
export default async function AdminProductsPage({ searchParams }: { searchParams: Promise<{ tab?: string }> }) {
  const tab = currentTab(tabs, (await searchParams).tab);
  return (
    <>
      <AdminTabs basePath="/admin/products" tabs={tabs} current={tab} />
      {tab === "products" && <ProductsPanel />}
      {tab === "inventory" && <InventoryPanel />}
    </>
  );
}
