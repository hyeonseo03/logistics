"use client";

import Image from "next/image";
import { useRef, useState } from "react";
import { applyPixabayImage, getImageCandidates } from "@/lib/api";
import type { ImageCandidate, ProductResponse } from "@/types/product";

// 상품 수정 화면: Pixabay 에서 사진 후보 3장을 찾아 하나 골라 바꾸기
// - 브라우저는 Pixabay 를 직접 부르지 않고, 우리 백엔드 API 만 부른다 (Pixabay 키는 백엔드에만 있다)
// - 후보 미리보기만 Pixabay 주소이고, 고르면 백엔드가 사진을 내려받아 우리 서버 주소(/uploads/...)로 저장한다
export default function PixabayImagePicker({
  productId,
  initialKeyword,
  onApplied,
}: {
  productId: number;
  initialKeyword: string; // 처음 검색어 (상품의 사진 검색어, 없으면 상품 이름)
  onApplied: (product: ProductResponse) => void | Promise<void>; // 사진을 바꾼 뒤 (초록 알림, 목록 새로고침은 부모가 한다)
}) {
  const [keyword, setKeyword] = useState(initialKeyword);
  const [candidates, setCandidates] = useState<ImageCandidate[] | null>(null); // null: 아직 안 찾아봄
  const [selectedId, setSelectedId] = useState<number | null>(null);
  const [loading, setLoading] = useState(false);
  const [applying, setApplying] = useState(false);
  const [message, setMessage] = useState<{ text: string; type: "error" | "info" } | null>(null);

  // 버튼을 빠르게 두 번 눌러도 요청은 한 번만 가도록 막는 표시
  // (state 는 화면이 다시 그려진 뒤에야 바뀌어서, 아주 빠른 두 번째 클릭은 막지 못할 수 있다. ref 는 바로 바뀐다)
  const busy = useRef(false);

  async function handleSearch() {
    if (busy.current) return;
    busy.current = true;
    setLoading(true);
    setMessage(null);
    setSelectedId(null);
    try {
      const result = await getImageCandidates(productId, keyword);
      setCandidates(result);
      if (result.length === 0) {
        setMessage({ text: "사진을 못 찾았어요. 다른 검색어(영어)로 찾아보세요.", type: "info" });
      }
    } catch (err) {
      setCandidates(null);
      setMessage({ text: err instanceof Error ? err.message : "사진을 찾지 못했습니다.", type: "error" });
    } finally {
      busy.current = false;
      setLoading(false);
    }
  }

  async function handleApply() {
    if (busy.current || selectedId === null) return;
    busy.current = true;
    setApplying(true);
    setMessage(null);
    try {
      const updated = await applyPixabayImage(productId, selectedId);
      setSelectedId(null);
      await onApplied(updated);
    } catch (err) {
      setMessage({ text: err instanceof Error ? err.message : "사진을 바꾸지 못했습니다.", type: "error" });
    } finally {
      busy.current = false;
      setApplying(false);
    }
  }

  const disabled = loading || applying;

  return (
    <div className="flex flex-col gap-3 rounded border border-dashed p-3">
      <div>
        <p className="font-medium">사진 자동으로 찾기</p>
        <p className="text-xs text-gray-500">무료 사진 사이트(Pixabay)에서 후보 3장을 찾아 줘요. 영어 검색어가 더 잘 찾아요.</p>
      </div>

      <div className="flex gap-2">
        <input
          value={keyword}
          onChange={(e) => setKeyword(e.target.value)}
          onKeyDown={(e) => {
            // 이 입력칸은 상품 폼 안에 있어서, Enter 를 그냥 두면 상품 "저장" 이 되어 버린다
            if (e.key === "Enter") {
              e.preventDefault();
              handleSearch();
            }
          }}
          placeholder="예: hair dryer"
          maxLength={100}
          className="min-w-0 flex-1 rounded border px-3 py-2"
        />
        <button
          type="button"
          onClick={handleSearch}
          disabled={disabled}
          className="whitespace-nowrap rounded border bg-white px-3 py-2 hover:bg-gray-50 disabled:opacity-50"
        >
          {loading ? "찾는 중..." : candidates === null ? "사진 후보 보기" : "다시 찾기"}
        </button>
      </div>

      {/* 후보 3장: 휴대폰 폭에서도 3칸 유지, 정사각형 */}
      {loading ? (
        <div className="grid grid-cols-3 gap-2" aria-label="사진을 찾는 중">
          {[1, 2, 3].map((n) => (
            <div key={n} className="aspect-square animate-pulse rounded bg-gray-200" />
          ))}
        </div>
      ) : (
        candidates &&
        candidates.length > 0 && (
          <div className="grid grid-cols-3 gap-2">
            {candidates.map((candidate) => {
              const selected = selectedId === candidate.pixabayId;
              return (
                <div key={candidate.pixabayId} className="min-w-0">
                  <button
                    type="button"
                    onClick={() => setSelectedId(candidate.pixabayId)}
                    disabled={applying}
                    aria-pressed={selected}
                    className={`relative block aspect-square w-full overflow-hidden rounded border-2 ${
                      selected ? "border-blue-600 ring-2 ring-blue-200" : "border-transparent hover:border-gray-300"
                    }`}
                  >
                    {/* unoptimized: Next.js 이미지 서버를 거치지 않고 미리보기 주소를 그대로 보여준다 */}
                    <Image
                      src={candidate.previewUrl}
                      alt={`사진 후보 (${candidate.author})`}
                      fill
                      unoptimized
                      sizes="33vw"
                      className="object-cover"
                    />
                    {selected && (
                      <span className="absolute right-1 top-1 rounded-full bg-blue-600 px-1.5 text-xs text-white">✓</span>
                    )}
                  </button>
                  <a
                    href={candidate.pageUrl}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="mt-1 block truncate text-[11px] text-gray-400 hover:underline"
                  >
                    by {candidate.author} · Pixabay
                  </a>
                </div>
              );
            })}
          </div>
        )
      )}

      {candidates && candidates.length > 0 && (
        <button
          type="button"
          onClick={handleApply}
          disabled={selectedId === null || disabled}
          className="self-start rounded bg-blue-600 px-4 py-2 text-white hover:bg-blue-700 disabled:bg-gray-400"
        >
          {applying ? "바꾸는 중..." : "이 사진으로 바꾸기"}
        </button>
      )}

      {message && (
        <p className={message.type === "error" ? "text-red-600" : "text-gray-600"}>{message.text}</p>
      )}
    </div>
  );
}
