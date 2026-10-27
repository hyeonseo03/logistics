// 쇼핑몰 화면 맨 아래 (상품 사진 출처 표시)
export default function Footer() {
  return (
    <footer className="mt-12 border-t py-6 text-center text-xs text-gray-400">
      <p>
        상품 사진 일부:{" "}
        <a href="https://pixabay.com" target="_blank" rel="noopener noreferrer" className="hover:underline">
          Pixabay
        </a>
      </p>
    </footer>
  );
}
