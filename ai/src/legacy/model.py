"""LSTM 수요 예측 모델

입력  x: (배치, 56일, 6가지 정보)   과거 판매량·가격·요일·주말·공휴일
      f: (배치, 14일, 4가지 정보)   앞으로 14일의 달력 (미리 알 수 있는 정보)
  → LSTM 2층 (hidden 64)            : 과거 56일을 날짜 순서대로 읽으며 패턴을 기억
  → 마지막 날의 상태 (64개 숫자)     : 56일 전체를 요약한 벡터
  → Linear(64→64) → ReLU → Linear(64→14)
  → 최근 7일 평균 수준 + 변화량 14개  : 다음 14일 판매량(정규화 값)

future=True 이면 요약 벡터에 미래 14일 달력(56개 숫자)을 붙여서 봅니다 (실험 2·3).
최종 모델(실험 1)은 future=False, base_days=7 입니다.
"""
import sys, pathlib; sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1]))  # src/ 의 공용 모듈 사용
import torch
from torch import nn

import config as C


class DemandLSTM(nn.Module):
    def __init__(self, n_features: int, hidden: int = C.HIDDEN, layers: int = C.LAYERS,
                 dropout: float = C.DROPOUT, horizon: int = C.OUTPUT_DAYS,
                 n_future: int = 4, future: bool = False, base_days: int = C.BASE_DAYS):
        super().__init__()
        self.future = future
        self.base_days = base_days
        self.lstm = nn.LSTM(n_features, hidden, num_layers=layers, batch_first=True, dropout=dropout)
        head_in = hidden + (horizon * n_future if future else 0)
        self.head = nn.Sequential(nn.Linear(head_in, hidden), nn.ReLU(), nn.Linear(hidden, horizon))

    def forward(self, x: torch.Tensor, f: torch.Tensor | None = None) -> torch.Tensor:
        out, _ = self.lstm(x)              # (B, 56, hidden)
        h = out[:, -1, :]                  # (B, hidden)
        if self.future:
            h = torch.cat([h, f.flatten(1)], dim=1)
        # 최근 N일 평균(정규화 값)을 기준으로 '변화량'만 배우게 하면 학습이 안정적입니다
        return x[:, -self.base_days:, 0].mean(dim=1, keepdim=True) + self.head(h)


def load_model(models_dir):
    """models/config.json + model.pt 로 학습된 모델을 불러옵니다."""
    import json
    cfg = json.loads((models_dir / "config.json").read_text())
    model = DemandLSTM(cfg["n_features"], cfg["hidden"], cfg["layers"], cfg["dropout"],
                       n_future=cfg.get("n_future", 4), future=cfg.get("future_calendar", False),
                       base_days=cfg.get("base_days", 7))
    model.load_state_dict(torch.load(models_dir / "model.pt"))
    model.eval()
    return model, cfg
