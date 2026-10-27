// 필터용 둥근 버튼 (선택되면 진한 파란색 + 굵은 글씨)
// 가로 스크롤 줄 안에서도 줄어들거나 줄바꿈되지 않게 shrink-0, whitespace-nowrap
export default function FilterButton({
  label,
  active,
  onClick,
}: {
  label: string;
  active: boolean;
  onClick: () => void;
}) {
  return (
    <button
      type="button"
      onClick={onClick}
      aria-pressed={active}
      className={`shrink-0 whitespace-nowrap rounded-full border px-4 py-1 text-sm ${
        active ? "border-blue-600 bg-blue-600 font-semibold text-white" : "bg-white hover:bg-gray-100"
      }`}
    >
      {label}
    </button>
  );
}
