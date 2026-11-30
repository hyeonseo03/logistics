"""키워드 실험: 기준 LSTM 입력에 '브랜드 검색량(키워드 수)'을 추가

brand_keyword_cnt.csv의 브랜드별 하루 검색량 → 상품의 브랜드에 연결
log1p 후 브랜드마다 학습 기간 평균 · 표준편차로 정규화 (테스트 정보 사용 안 함)
같은 상품 2,000개 · 시드 1·2·3 · 기준(A1)과 나머지 설정 동일
실행: python src/exp_keyword.py → outputs/experiments/keyword.json
"""
import sys, pathlib; sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1]))  # src/ 의 공용 모듈 사용
import copy, json, time
import numpy as np, pandas as pd, torch
from torch import nn
import config as C
import experiment as E

data = E.load()
prods = np.sort(np.random.default_rng(E.PRODUCT_SEED).choice(len(data["ids"]), E.N_PRODUCTS, replace=False))
dates = list(data["dates"])
kw = pd.read_csv(C.RAW / "brand_keyword_cnt.csv").set_index("브랜드")[dates].fillna(0)
brand = pd.read_csv(C.RAW / "train.csv", usecols=["ID", "브랜드"]).set_index("ID").loc[data["ids"], "브랜드"].values
t_end = dates.index(C.TRAIN_END) + 1
lk = np.log1p(kw.to_numpy(np.float32))
m, s = lk[:, :t_end].mean(1, keepdims=True), lk[:, :t_end].std(1, keepdims=True); s[s < 1e-3] = 1
kz = ((lk - m) / s).astype(np.float32)
row = {b: i for i, b in enumerate(kw.index)}
K = kz[[row[b] for b in brand]]                              # (상품, 날짜)

def run(seed, use_kw):
    torch.manual_seed(seed); np.random.seed(seed); rng = np.random.default_rng(seed)
    X = E.build_inputs(data, E.BASE["features"])
    if use_kw: X = np.concatenate([X, K[..., None]], 2).astype(np.float32)
    Y = data["scaled"]; days = E.BASE["input_days"]
    tr, va, te = E.train_valid_starts(data, days)
    tp, ts = np.repeat(prods, len(tr)), np.tile(tr, len(prods)); vp, vs = np.repeat(prods, len(va)), np.tile(va, len(prods))
    net = E.make_model(E.BASE, X.shape[2]); opt = torch.optim.Adam(net.parameters(), lr=1e-3); lf = nn.L1Loss()
    best, bs, bad, t0 = 1e9, None, 0, time.time()
    for ep in range(E.MAX_EPOCHS):
        net.train(); o = rng.permutation(len(tp))
        for i in range(0, len(o), 512):
            b = o[i:i + 512]; x, y = E.batch(X, Y, tp[b], ts[b], days)
            opt.zero_grad(); lf(net(x), y).backward(); nn.utils.clip_grad_norm_(net.parameters(), 1.0); opt.step()
        net.eval()
        with torch.no_grad():
            x, y = E.batch(X, Y, vp, vs, days); v = lf(net(x), y).item()
        if v < best - 1e-4: best, bs, bad = v, copy.deepcopy(net.state_dict()), 0
        else:
            bad += 1
            if bad >= E.PATIENCE: break
    net.load_state_dict(bs); errs = []
    with torch.no_grad():
        for t in te:
            x, _ = E.batch(X, Y, prods, np.full(len(prods), t), days)
            p = np.clip(np.expm1(net(x).numpy() * data["std"][prods, None] + data["mean"][prods, None]), 0, None)
            errs.append(np.abs(p - data["qty"][prods, t:t + 14]).mean())
    return float(np.mean(errs)), time.time() - t0

out = {"keyword": []}
for seed in E.SEEDS:
    mae, sec = run(seed, True); out["keyword"].append(mae)
    print(f"keyword seed{seed} MAE {mae:.3f} {sec:.0f}s", flush=True)
out["avg"] = float(np.mean(out["keyword"])); out["spread"] = float(max(out["keyword"]) - min(out["keyword"]))
(C.OUTPUTS / "experiments" / "keyword.json").write_text(json.dumps(out, indent=1))
print("done", out)
