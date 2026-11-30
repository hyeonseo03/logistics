"use client";

import { useCallback, useEffect, useState } from "react";
import ProductForm from "@/components/admin/ProductForm";
import { useToast } from "@/components/common/Toast";
import ProductImage from "@/components/product/ProductImage";
import {
  autoFillImages,
  createProduct,
  deleteProduct,
  getAdminProducts,
  getCategories,
  updateProduct,
  uploadProductImage,
} from "@/lib/api";
import { formatPrice } from "@/lib/format";
import type { Category, ProductRequest, ProductResponse } from "@/types/product";

const emptyProduct: ProductRequest = {
  categoryId: 0,
  name: "",
  description: "",
  price: 0,
  discountRate: 0,
  optionName: null,
  imageUrl: null,
  imageKeyword: null,
};

// 상품 관리: 목록(카테고리·이름 검색) + 등록 + 수정(사진 업로드·사진 후보 고르기) + 삭제 + 사진 자동 채우기
export default function ProductsPanel() {
  const [products, setProducts] = useState<ProductResponse[] | null>(null);
  const [categories, setCategories] = useState<Category[]>([]);
  const [loadError, setLoadError] = useState("");
  const [adding, setAdding] = useState(false); // 등록 폼을 열었는지
  const [editingId, setEditingId] = useState<number | null>(null); // 수정 중인 상품
  const [deletingId, setDeletingId] = useState<number | null>(null);
  const [autoFilling, setAutoFilling] = useState(false);
  // 목록 거르기 (화면에서만 거른다)
  const [filterCategoryId, setFilterCategoryId] = useState(0); // 0: 전체
  const [searchName, setSearchName] = useState("");
  const { showToast } = useToast();

  const reload = useCallback(async () => {
    try {
      setProducts(await getAdminProducts());
      setLoadError("");
    } catch (err) {
      setLoadError(err instanceof Error ? err.message : "상품 목록을 불러오지 못했습니다.");
    }
  }, []);

  useEffect(() => {
    Promise.all([getAdminProducts(), getCategories()])
      .then(([productList, categoryList]) => {
        setProducts(productList);
        setCategories(categoryList);
      })
      .catch((err) => setLoadError(err instanceof Error ? err.message : "상품 목록을 불러오지 못했습니다."));
  }, []);

  // 사진은 상품을 저장한 다음에 올린다 (새 상품은 id 가 있어야 올릴 수 있으므로)
  // 사진만 실패하면 상품은 저장된 채로 두고 실패 알림만 보여준다
  async function uploadImageAfterSave(productId: number, imageFile: File | null) {
    if (!imageFile) return;
    try {
      await uploadProductImage(productId, imageFile);
      showToast("상품 사진을 올렸습니다.");
    } catch (err) {
      showToast(err instanceof Error ? err.message : "사진을 올리지 못했습니다.", "error");
    }
  }

  async function handleCreate(request: ProductRequest, imageFile: File | null) {
    const created = await createProduct(request);
    showToast(`'${created.name}' 상품을 등록했습니다. 재고 관리에서 재고를 넣어 주세요.`);
    if (imageFile) {
      await uploadImageAfterSave(created.id, imageFile);
    } else if (created.imageUrl) {
      // 사진을 안 골랐으면 백엔드가 Pixabay 에서 사진을 찾아 넣어 준다 (응답의 imageUrl 로 결과를 안다)
      showToast("사진을 자동으로 찾았어요.");
    } else {
      showToast("사진을 못 찾아 기본 그림을 넣었어요. 수정 화면에서 다른 검색어로 찾아볼 수 있어요.", "info");
    }
    setAdding(false);
    await reload();
  }

  async function handleUpdate(productId: number, request: ProductRequest, imageFile: File | null) {
    const updated = await updateProduct(productId, request);
    showToast(`'${updated.name}' 상품을 수정했습니다.`);
    await uploadImageAfterSave(productId, imageFile);
    await reload();
  }

  async function handleImageApplied(product: ProductResponse) {
    showToast(`'${product.name}' 사진을 바꿨어요.`);
    await reload(); // 목록 썸네일과 수정 폼 미리보기에 바로 반영
  }

  async function handleAutoFill() {
    if (autoFilling) return;
    const message =
      "사진이 없는 상품에 사진을 자동으로 넣을까요?\n상품이 많으면 수십 초 걸릴 수 있어요. (직접 올린 사진은 바뀌지 않아요)";
    if (!window.confirm(message)) return;
    setAutoFilling(true);
    try {
      const result = await autoFillImages();
      showToast(`${result.filled}개 채움, ${result.failed}개 실패`, result.failed > 0 && result.filled === 0 ? "info" : "success");
      await reload();
    } catch (err) {
      showToast(err instanceof Error ? err.message : "사진을 채우지 못했습니다.", "error");
    } finally {
      setAutoFilling(false);
    }
  }

  async function handleDelete(product: ProductResponse) {
    if (!window.confirm(`'${product.name}' 상품을 삭제할까요?\n장바구니·재고 정보도 함께 삭제됩니다.`)) return;
    setDeletingId(product.id);
    try {
      await deleteProduct(product.id);
      showToast(`'${product.name}' 상품을 삭제했습니다.`);
      if (editingId === product.id) setEditingId(null);
      await reload();
    } catch (err) {
      // 주문된 적 있는 상품이면 409 "주문 이력이 있는 상품은 삭제할 수 없습니다."
      showToast(err instanceof Error ? err.message : "삭제하지 못했습니다.", "error");
    } finally {
      setDeletingId(null);
    }
  }

  const editing = products?.find((p) => p.id === editingId) ?? null;
  const missingImageCount = products?.filter((p) => !p.imageUrl).length ?? 0;
  const visibleProducts = (products ?? []).filter(
    (p) =>
      (filterCategoryId === 0 || p.categoryId === filterCategoryId) &&
      p.name.toLowerCase().includes(searchName.trim().toLowerCase())
  );

  return (
    <div className="p-4 sm:p-8">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h1 className="text-2xl font-bold">상품 관리</h1>
        <div className="flex flex-wrap gap-2">
          <button
            type="button"
            onClick={handleAutoFill}
            disabled={autoFilling || !products}
            className="rounded border bg-white px-4 py-2 text-sm hover:bg-gray-50 disabled:opacity-50"
          >
            {autoFilling ? "사진 채우는 중..." : `사진 없는 상품 자동 채우기${products ? ` (${missingImageCount})` : ""}`}
          </button>
          {!adding && (
            <button
              type="button"
              onClick={() => {
                setEditingId(null);
                setAdding(true);
              }}
              className="rounded bg-blue-600 px-4 py-2 text-sm text-white hover:bg-blue-700"
            >
              + 상품 등록
            </button>
          )}
        </div>
      </div>

      {adding && (
        <section className="mt-6">
          <h2 className="mb-2 font-semibold">새 상품 등록</h2>
          <ProductForm
            categories={categories}
            initial={{ ...emptyProduct, categoryId: categories[0]?.id ?? 0 }}
            submitLabel="등록"
            onSubmit={handleCreate}
            onCancel={() => setAdding(false)}
          />
        </section>
      )}

      {editing && (
        <section className="mt-6">
          <h2 className="mb-2 font-semibold">상품 수정 · {editing.name}</h2>
          <ProductForm
            key={editing.id}
            categories={categories}
            initial={{
              categoryId: editing.categoryId,
              name: editing.name,
              description: editing.description,
              price: editing.price,
              discountRate: editing.discountRate,
              optionName: editing.optionName,
              imageUrl: editing.imageUrl,
              imageKeyword: editing.imageKeyword ?? null,
            }}
            submitLabel="수정 저장"
            onSubmit={(request, imageFile) => handleUpdate(editing.id, request, imageFile)}
            onCancel={() => setEditingId(null)}
            productId={editing.id}
            onImageApplied={handleImageApplied}
          />
        </section>
      )}

      {loadError && <p className="mt-6 rounded border border-red-200 bg-red-50 p-4 text-red-700">{loadError}</p>}

      {!products ? (
        !loadError && <p className="mt-10 text-gray-500">불러오는 중...</p>
      ) : (
        <>
          {/* 목록 거르기: 카테고리 + 이름 검색 */}
          <div className="mt-6 flex flex-wrap items-center gap-2 text-sm">
            <select
              value={filterCategoryId}
              onChange={(e) => setFilterCategoryId(Number(e.target.value))}
              className="rounded border bg-white px-3 py-2"
              aria-label="카테고리로 거르기"
            >
              <option value={0}>전체 카테고리</option>
              {categories.map((category) => (
                <option key={category.id} value={category.id}>
                  {category.name}
                </option>
              ))}
            </select>
            <input
              value={searchName}
              onChange={(e) => setSearchName(e.target.value)}
              placeholder="상품 이름으로 찾기"
              className="min-w-0 flex-1 rounded border bg-white px-3 py-2 sm:max-w-xs"
            />
            <span className="text-gray-500">
              {visibleProducts.length} / {products.length}개
            </span>
          </div>

          <div className="mt-3 overflow-x-auto rounded border bg-white">
            <table className="w-full text-left text-sm">
              <thead className="bg-gray-100 text-gray-600">
                <tr>
                  <th className="px-4 py-3">사진</th>
                  <th className="px-4 py-3">상품</th>
                  <th className="px-4 py-3">카테고리</th>
                  <th className="px-4 py-3 text-right">판매가</th>
                  <th className="px-4 py-3 text-right">판매가능재고</th>
                  <th className="px-4 py-3">관리</th>
                </tr>
              </thead>
              <tbody className="divide-y">
                {visibleProducts.length === 0 && (
                  <tr>
                    <td colSpan={6} className="px-4 py-10 text-center text-gray-500">
                      조건에 맞는 상품이 없습니다.
                    </td>
                  </tr>
                )}
                {visibleProducts.map((product) => (
                  <tr key={product.id} className={editingId === product.id ? "bg-blue-50" : ""}>
                    <td className="px-4 py-2">
                      <div className="w-12">
                        <ProductImage
                          imageUrl={product.imageUrl}
                          name={product.name}
                          categoryName={product.categoryName}
                          size="small"
                        />
                      </div>
                    </td>
                    <td className="px-4 py-2">
                      <p className="font-medium">{product.name}</p>
                      {product.optionName && <p className="text-xs text-gray-500">{product.optionName}</p>}
                    </td>
                    <td className="px-4 py-2 text-gray-600">{product.categoryName}</td>
                    <td className="whitespace-nowrap px-4 py-2 text-right">
                      {product.discountRate > 0 && <span className="mr-1 font-semibold text-red-500">{product.discountRate}%</span>}
                      {formatPrice(product.salePrice)}
                      {product.discountRate > 0 && (
                        <p className="text-xs text-gray-400 line-through">{formatPrice(product.price)}</p>
                      )}
                    </td>
                    <td className={`px-4 py-2 text-right ${product.totalStock === 0 ? "font-semibold text-red-600" : ""}`}>
                      {product.totalStock === 0 ? "품절" : `${product.totalStock}개`}
                    </td>
                    <td className="px-4 py-2">
                      <div className="flex gap-2">
                        <button
                          type="button"
                          onClick={() => {
                            setAdding(false);
                            setEditingId(product.id);
                            window.scrollTo({ top: 0, behavior: "smooth" });
                          }}
                          className="whitespace-nowrap rounded border px-2 py-1 hover:bg-gray-50"
                        >
                          수정
                        </button>
                        <button
                          type="button"
                          onClick={() => handleDelete(product)}
                          disabled={deletingId === product.id}
                          className="whitespace-nowrap rounded border border-red-300 px-2 py-1 text-red-600 hover:bg-red-50 disabled:opacity-50"
                        >
                          {deletingId === product.id ? "삭제 중..." : "삭제"}
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </>
      )}
    </div>
  );
}
