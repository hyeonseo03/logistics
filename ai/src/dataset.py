"""STEP 4. 문제·정답 만들기

전처리 결과에서 (상품, 시작일) 쌍을 골라 56일 문제 + 14일 정답을 잘라 냅니다.
배열을 미리 다 만들면 메모리가 커서, 배치마다 numpy 인덱싱으로 그때그때 잘라 씁니다.
"""
import numpy as np
import config as C

N_FEATURES = 6   # 판매량, 가격, 요일 sin, 요일 cos, 주말, 공휴일
N_FUTURE = 4     # 앞으로 14일의 요일 sin, 요일 cos, 주말, 공휴일


def load():
    d = np.load(C.PROCESSED / "dataset.npz", allow_pickle=True)
    return {k: d[k] for k in d.files}


def day_index(data, date_str):
    return int(np.where(data["dates"] == date_str)[0][0])


def window_starts(data):
    """기간별로 '정답 첫날'의 위치 목록을 돌려줍니다."""
    t_end = day_index(data, C.TRAIN_END) + 1
    v_end = day_index(data, C.VAL_END) + 1
    s_end = day_index(data, C.TEST_END) + 1
    I, O = C.INPUT_DAYS, C.OUTPUT_DAYS
    # 학습: 정답 14일이 학습 기간 안에 끝나는 창만, 7일 간격 (마지막 창에 맞춰 정렬)
    last = t_end - O
    train = list(range(last, I - 1, -C.STRIDE))[::-1]
    val = list(range(t_end, v_end - O + 1, O))         # 12/29, 1/12
    test = list(range(v_end, s_end - O + 1, O))        # 1/26, 2/9
    return train, val, test


def make_batch(data, prod_idx, target_start):
    """prod_idx, target_start: 같은 길이의 정수 배열 → (x, f, y) 텐서
    x: 지난 56일 (판매량·가격·날짜 정보), f: 앞으로 14일의 달력(요일·주말·공휴일), y: 정답 14일
    """
    I, O = C.INPUT_DAYS, C.OUTPUT_DAYS
    in_cols = target_start[:, None] + np.arange(-I, 0)[None, :]      # (B, 56)
    out_cols = target_start[:, None] + np.arange(0, O)[None, :]      # (B, 14)
    p = prod_idx[:, None]
    x = np.concatenate([
        data["scaled"][p, in_cols][..., None],
        data["price_feat"][p, in_cols][..., None],
        data["day_feat"][in_cols],
    ], axis=2)                                                        # (B, 56, 6)
    f = data["day_feat"][out_cols]                                    # (B, 14, 4) 미래 달력은 미리 알 수 있음
    y = data["scaled"][p, out_cols]                                   # (B, 14)
    import torch
    return torch.from_numpy(x), torch.from_numpy(np.ascontiguousarray(f)), torch.from_numpy(y)


def pairs(n_products, starts):
    p = np.repeat(np.arange(n_products), len(starts))
    s = np.tile(np.asarray(starts), n_products)
    return p, s


def inverse(data, prod_idx, scaled_pred):
    """정규화된 예측 → 실제 판매 개수"""
    m = data["mean"][prod_idx][:, None]
    s = data["std"][prod_idx][:, None]
    return np.clip(np.expm1(scaled_pred * s + m), 0, None)


if __name__ == "__main__":
    d = load()
    tr, va, te = window_starts(d)
    n = len(d["ids"])
    print(f"학습 창 {len(tr)}개/상품 → {len(tr) * n:,}쌍, 검증 {len(va)}개, 테스트 {len(te)}개")
    print("검증 정답 시작:", [d['dates'][i] for i in va], "테스트 정답 시작:", [d['dates'][i] for i in te])
    x, f, y = make_batch(d, np.array([0, 1]), np.array([tr[0], tr[1]]))
    print("x", tuple(x.shape), "f", tuple(f.shape), "y", tuple(y.shape))
