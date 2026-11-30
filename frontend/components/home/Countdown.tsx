"use client";

import { useEffect, useState } from "react";

// 오늘 자정까지 남은 시간 "05:12:09" (1초마다 갱신). 오늘의 특가 마감 표시용
function untilMidnight(): string {
  const now = new Date();
  const midnight = new Date(now.getFullYear(), now.getMonth(), now.getDate() + 1);
  const seconds = Math.max(0, Math.floor((midnight.getTime() - now.getTime()) / 1000));
  const two = (n: number) => String(n).padStart(2, "0");
  return `${two(Math.floor(seconds / 3600))}:${two(Math.floor((seconds % 3600) / 60))}:${two(seconds % 60)}`;
}

export default function Countdown() {
  const [text, setText] = useState(""); // 서버에서 그린 화면과 시간이 달라지지 않게 처음엔 비워 둔다

  useEffect(() => {
    // 화면이 뜨면 바로 한 번, 그다음 1초마다 갱신 (첫 갱신도 타이머로 해서 effect 안에서 바로 setState 하지 않는다)
    const first = setTimeout(() => setText(untilMidnight()), 0);
    const timer = setInterval(() => setText(untilMidnight()), 1000);
    return () => {
      clearTimeout(first);
      clearInterval(timer);
    };
  }, []);

  return <span className="font-mono tabular-nums">{text || "--:--:--"}</span>;
}
