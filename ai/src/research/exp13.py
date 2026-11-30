"""13주차: 약점 보완 실험

1) DLinear + 공휴일 정보 (DLinear-H): 앞으로 14일 달력(요일·주말·공휴일)과 지난 기간 공휴일 표시를 직선 계산으로 더함
2) 다른 명절로 확인: 2022년 추석(9/9~12) 직후를 테스트 기간으로 (정규화도 새 학습 기간으로 다시 계산)
3) 앙상블: DLinear와 Attention의 예측을 평균

모든 실험: 같은 상품 2,000개 · 시드 1·2·3 · 3번 연속 검증이 안 좋아지면 멈춤
실행: python src/exp13.py   →  outputs/exp13/results.json
"""
import sys, pathlib; sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1]))  # src/ 의 공용 모듈 사용
import copy, json, time
import numpy as np, torch
from torch import nn
import config as C
import experiment as E

OUT = C.OUTPUTS / "exp13"
H = C.OUTPUT_DAYS

SPLITS = {
    "seol": dict(name="설 직후 (기존 테스트)", train_end="2022-12-28", val=["2022-12-29", "2023-01-12"], test=["2023-01-26", "2023-02-09"]),
    "chuseok": dict(name="추석 직후 (새 테스트)", train_end="2022-08-15", val=["2022-08-16", "2022-08-30"], test=["2022-09-13", "2022-09-27"]),
}


class DLinearH(nn.Module):
    """DLinear + 달력 정보: 판매량(큰 흐름 + 나머지) 직선 계산에 '앞으로 14일 달력'과 '지난 공휴일'을 직선 계산으로 더함"""
    def __init__(self, days, kernel=7):
        super().__init__()
        self.base = E.DLinear(days, kernel=kernel)
        self.future = nn.Linear(H * 4, H)      # 앞으로 14일 요일(sin·cos)·주말·공휴일
        self.past_hol = nn.Linear(days, H)     # 지난 기간 중 공휴일이었던 날
        for m in (self.future, self.past_hol):
            nn.init.zeros_(m.weight); nn.init.zeros_(m.bias)

    def forward(self, x, f):
        return self.base(x) + self.future(f.flatten(1)) + self.past_hol(x[:, :, -1])


def setup(data, split):
    d = data["dates"]; idx = lambda s: int(np.where(d == s)[0][0])
    t_end = idx(split["train_end"]) + 1
    logq = np.log1p(data["qty"])
    mean = logq[:, :t_end].mean(1); std = logq[:, :t_end].std(1); std[std < 1e-3] = 1.0
    scaled = ((logq - mean[:, None]) / std[:, None]).astype(np.float32)
    return t_end, scaled, mean, std, [idx(s) for s in split["val"]], [idx(s) for s in split["test"]]


def inputs(data, scaled, model):
    day = data["day_feat"]; n, t = scaled.shape
    if model == "dlinear":
        cols = [scaled[..., None]]
    elif model == "dlinear_h":
        cols = [scaled[..., None], np.broadcast_to(day[None, :, 3:4], (n, t, 1))]          # 판매량 + 공휴일 표시
    else:                                                                                  # 기준과 같은 정보
        cols = [scaled[..., None], data["price_feat"][..., None], np.broadcast_to(day[None], (n, t, 4))]
    return np.concatenate(cols, 2).astype(np.float32)


def batch(X, Y, day, prod, start, days):
    ic = start[:, None] + np.arange(-days, 0)[None]; oc = start[:, None] + np.arange(H)[None]
    p = prod[:, None]
    return torch.from_numpy(X[p, ic]), torch.from_numpy(np.ascontiguousarray(day[oc])), torch.from_numpy(Y[p, oc])


def run(data, prods, split, model, days, seed):
    torch.manual_seed(seed); np.random.seed(seed); rng = np.random.default_rng(seed)
    t_end, Y, mean, std, va, te = setup(data, split)
    X = inputs(data, Y, model); day = data["day_feat"]
    tr = list(range(t_end - H, days - 1, -C.STRIDE))[::-1]
    tp, ts = np.repeat(prods, len(tr)), np.tile(tr, len(prods))
    vp, vs = np.repeat(prods, len(va)), np.tile(va, len(prods))
    if model == "dlinear": net = E.DLinear(days)
    elif model == "dlinear_h": net = DLinearH(days)
    else: net = E.RNNModel(X.shape[2], model, 64, 2)
    fwd = (lambda x, f: net(x, f)) if model == "dlinear_h" else (lambda x, f: net(x))
    opt = torch.optim.Adam(net.parameters(), lr=1e-3); lf = nn.L1Loss()
    best, bs, bad, t0 = 1e9, None, 0, time.time()
    for ep in range(E.MAX_EPOCHS):
        net.train(); o = rng.permutation(len(tp))
        for i in range(0, len(o), 512):
            b = o[i:i + 512]; x, f, y = batch(X, Y, day, tp[b], ts[b], days)
            opt.zero_grad(); lf(fwd(x, f), y).backward(); nn.utils.clip_grad_norm_(net.parameters(), 1.0); opt.step()
        net.eval()
        with torch.no_grad():
            x, f, y = batch(X, Y, day, vp, vs, days); v = lf(fwd(x, f), y).item()
        if v < best - 1e-4: best, bs, bad = v, copy.deepcopy(net.state_dict()), 0
        else:
            bad += 1
            if bad >= E.PATIENCE: break
    net.load_state_dict(bs)
    preds = []
    with torch.no_grad():
        for t in te:
            x, f, _ = batch(X, Y, day, prods, np.full(len(prods), t), days)
            preds.append(np.clip(np.expm1(fwd(x, f).numpy() * std[prods, None] + mean[prods, None]), 0, None))
    return np.stack(preds), time.time() - t0, sum(p.numel() for p in net.parameters())


def score(P, data, prods, te):
    q = data["qty"]; A = np.stack([q[prods, t:t + H] for t in te])
    lvl = q[prods, te[0] - 56:te[0]].mean(1); big = lvl >= 10
    e = np.abs(P - A)
    return dict(mae=float(e.mean()), w1=float(e[0].mean()), w2=float(e[1].mean()), big=float(e[:, big].mean()))


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    data = E.load()
    prods = np.sort(np.random.default_rng(E.PRODUCT_SEED).choice(len(data["ids"]), E.N_PRODUCTS, replace=False))
    plan = {
        "seol": [("attn", 56), ("dlinear", 28), ("dlinear_h", 28)],
        "chuseok": [("lstm", 56), ("attn", 56), ("dlinear", 28), ("dlinear_h", 28)],
    }
    res = {}
    for sk, models in plan.items():
        split = SPLITS[sk]; _, _, _, _, _, te = setup(data, split)
        q = data["qty"]
        four = np.stack([np.repeat(q[prods, t - 28:t].mean(1, keepdims=True), H, 1) for t in te])
        res[sk] = {"4주 평균": {"runs": [score(four, data, prods, te)]}}
        preds = {}
        for m, days in models:
            key = f"{m}_{days}"; runs = []
            for seed in E.SEEDS:
                P, sec, npar = run(data, prods, split, m, days, seed)
                preds[(key, seed)] = P
                r = score(P, data, prods, te); r.update(sec=sec, params=npar); runs.append(r)
                print(f"[{sk}] {key} seed{seed} MAE {r['mae']:.3f} w1 {r['w1']:.3f} w2 {r['w2']:.3f} big {r['big']:.2f} {sec:.0f}s", flush=True)
            res[sk][key] = {"runs": runs}
        for a, b in [("dlinear_28", "attn_56"), ("dlinear_h_28", "attn_56")]:
            runs = []
            for seed in E.SEEDS:
                r = score((preds[(a, seed)] + preds[(b, seed)]) / 2, data, prods, te); runs.append(r)
            res[sk][f"ens_{a}+{b}"] = {"runs": runs}
            print(f"[{sk}] ensemble {a}+{b} MAE {np.mean([r['mae'] for r in runs]):.3f}", flush=True)
        for k, v in res[sk].items():
            rs = v["runs"]
            v["avg"] = {m: float(np.mean([r[m] for r in rs])) for m in rs[0]}
            v["spread"] = float(max(r["mae"] for r in rs) - min(r["mae"] for r in rs))
        (OUT / "results.json").write_text(json.dumps(res, ensure_ascii=False, indent=1))
    print("done")


if __name__ == "__main__":
    main()
