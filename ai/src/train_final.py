"""최종 모델 학습: DLinear(28일) + Attention(56일 · 달력 정보) → 쇼핑몰 예측에 사용

실험(src/research/exp14.py)에서 고른 조합을 전체 15,890개 상품으로 한 번씩 학습해 models/ 에 저장한다.
  - 학습 기간: 2022-01-01 ~ 2023-01-25 (가장 최근까지 사용)
  - 검증 기간: 2023-01-26 ~ 02-22 (검증 점수가 3번 연속 안 좋아지면 멈추고, 가장 좋았던 순간을 저장)
  - 쇼핑몰에는 브랜드 검색량(키워드) 데이터가 없어서 Attention은 '판매량 + 달력(요일·주말·공휴일)'만 쓴다

실행: python src/preprocess.py  (처음 한 번)
      python src/train_final.py  →  models/dlinear.pt, models/attention.pt, models/model_config.json
"""
import copy, json, time
import numpy as np, torch
from torch import nn
import config as C
import experiment as E

TRAIN_END, VAL_START = "2023-01-25", "2023-01-26"
SPECS = {
    "dlinear":   dict(kind="dlinear", days=28, features=["sales"]),
    "attention": dict(kind="attn",    days=56, features=["sales", "dow_sin", "dow_cos", "weekend", "holiday"]),
}


def build_x(data, spec):
    if spec["kind"] == "dlinear":
        return data["scaled"][..., None].astype(np.float32)
    n, t = data["scaled"].shape
    return np.concatenate([data["scaled"][..., None], np.broadcast_to(data["day_feat"][None], (n, t, 4))], 2).astype(np.float32)


def make(spec, n_feat):
    return E.DLinear(spec["days"]) if spec["kind"] == "dlinear" else E.RNNModel(n_feat, "attn", 64, 2)


def train(data, name, spec, seed=1):
    torch.manual_seed(seed); np.random.seed(seed); rng = np.random.default_rng(seed)
    dates = list(data["dates"]); t_end = dates.index(TRAIN_END) + 1; v0 = dates.index(VAL_START)
    days, H = spec["days"], C.OUTPUT_DAYS
    X, Y = build_x(data, spec), data["scaled"]
    prods = np.arange(len(data["ids"]))
    tr = list(range(t_end - H, days - 1, -C.STRIDE))[::-1]
    va = [v0, v0 + H]
    tp, ts = np.repeat(prods, len(tr)), np.tile(tr, len(prods))
    vp, vs = np.repeat(prods, len(va)), np.tile(va, len(prods))
    net = make(spec, X.shape[2]); opt = torch.optim.Adam(net.parameters(), lr=1e-3); lf = nn.L1Loss()
    best, bs, bad, t0 = 1e9, None, 0, time.time()
    for ep in range(1, E.MAX_EPOCHS + 1):
        net.train(); o = rng.permutation(len(tp))
        for i in range(0, len(o), 512):
            b = o[i:i + 512]; x, y = E.batch(X, Y, tp[b], ts[b], days)
            opt.zero_grad(); lf(net(x), y).backward(); nn.utils.clip_grad_norm_(net.parameters(), 1.0); opt.step()
        net.eval()
        with torch.no_grad():
            v = np.mean([lf(net(x), y).item() for x, y in
                         (E.batch(X, Y, vp[i:i + 20000], vs[i:i + 20000], days) for i in range(0, len(vp), 20000))])
        print(f"[{name}] epoch {ep:2d} | 검증 {v:.4f} | {time.time() - t0:.0f}s", flush=True)
        if v < best - 1e-4: best, bs, bad = v, copy.deepcopy(net.state_dict()), 0   # 가장 좋았던 순간을 '복사'해서 보관
        else:
            bad += 1
            if bad >= E.PATIENCE: break
    torch.save(bs, C.MODELS / f"{name}.pt")
    return dict(best_val_loss=round(best, 4), epochs=ep, seconds=round(time.time() - t0), params=sum(p.numel() for p in net.parameters()))


def main():
    C.MODELS.mkdir(exist_ok=True)
    data = E.load()
    info = {}
    for name, spec in SPECS.items():
        info[name] = {**spec, **train(data, name, spec)}
    cfg = {"output_days": C.OUTPUT_DAYS, "ensemble": "dlinear 와 attention 예측의 평균", "train_end": TRAIN_END, "models": info,
           "day_features": "dow_sin = sin(2π·요일/7), dow_cos = cos(2π·요일/7), weekend = 토·일, holiday = 한국 공휴일 (요일: 월=0)",
           "scaling": "log1p(판매량) 후 상품마다 평균을 빼고 표준편차로 나눔"}
    (C.MODELS / "model_config.json").write_text(json.dumps(cfg, ensure_ascii=False, indent=2))
    print(json.dumps(cfg, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
