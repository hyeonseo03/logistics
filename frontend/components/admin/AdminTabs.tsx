import Link from "next/link";

export interface AdminTab {
  key: string; // 주소의 ?tab= 값 (첫 번째 탭은 ?tab 없이도 열린다)
  label: string;
}

// 관리자 화면 위쪽 탭. 누르면 같은 화면의 ?tab=key 주소로 이동한다 (새로고침해도 같은 탭이 열린다)
export default function AdminTabs({ basePath, tabs, current }: { basePath: string; tabs: AdminTab[]; current: string }) {
  return (
    <nav className="flex gap-1 border-b bg-white px-4 sm:px-8">
      {tabs.map((tab, index) => {
        const active = tab.key === current;
        const href = index === 0 ? basePath : `${basePath}?tab=${tab.key}`;
        return (
          <Link
            key={tab.key}
            href={href}
            aria-current={active ? "page" : undefined}
            className={`-mb-px border-b-2 px-4 py-3 text-sm font-semibold ${
              active ? "border-blue-600 text-blue-700" : "border-transparent text-gray-500 hover:text-gray-800"
            }`}
          >
            {tab.label}
          </Link>
        );
      })}
    </nav>
  );
}

// ?tab= 값이 목록에 없으면 첫 번째 탭
export function currentTab(tabs: AdminTab[], tab: string | undefined): string {
  return tabs.some((t) => t.key === tab) ? tab! : tabs[0].key;
}
