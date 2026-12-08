import type { NextConfig } from "next";

// 백엔드 주소 (Next.js 서버가 안에서 호출하는 주소). 배포할 때 EC2 한 대면 기본값 그대로 쓴다
// 주의: rewrites 는 `npm run build` 할 때 정해지므로, 바꾸려면 BACKEND_URL 을 넣고 다시 빌드한다
const backendUrl = process.env.BACKEND_URL ?? "http://localhost:8080";

const nextConfig: NextConfig = {
  // 브라우저는 프론트(3000) 하나로만 접속하고, /api 와 /uploads 는 Next.js 서버가 백엔드로 넘겨준다
  // (.env 의 NEXT_PUBLIC_API_URL 을 빈 값으로 두면 lib/api.ts 가 "/api/..." 상대 경로로 호출한다)
  async rewrites() {
    return [
      { source: "/api/:path*", destination: `${backendUrl}/api/:path*` },
      { source: "/uploads/:path*", destination: `${backendUrl}/uploads/:path*` },
    ];
  },
  experimental: {
    // 백엔드로 넘겨줄 때 기다리는 시간. 기본 30초라 [예측 다시 실행](최대 3분)이 끊기므로 200초로 늘린다
    proxyTimeout: 200_000,
  },
};

export default nextConfig;
