"""
WESAD 원본(S<번호>.pkl)에서 워치 시연용 센서 재생 데이터를 만든다.

손목(E4) 원시 신호를 1초 배치(BVP 64개, ACC 32개 {x,y,z}, EDA 4개)로 잘라
wear/src/main/assets/wesad_demo.json 에 저장한다. 값은 정규화·리샘플링 없이 원본 그대로.
워치(WatchSensorReplay)가 관찰 세션 중 1초마다 POST /api/v1/sensor-batches 로 보내면
서버의 Redis 워커가 60초씩 모아 AI 모델로 판정한다.

기본 구간: S7 평상시 180초(401~581초) → 스트레스 180초(3127~3307초).
서버 운영 기준(event-policy=alert): 관찰 3분 이후, 60초 윈도우 2개가 연속으로 각각 0.8 이상.
로컬에서 백엔드 model_features + ai_service 모델로 확인한 결과 (같은 아이로 4번 반복해도 동일):
  평상시 3개 normal → 스트레스 0.99 / 0.98 / 0.99  → 관찰 약 5분에 사건 생성.
(S2 스트레스 구간은 최고 0.78이라 alert 기준을 넘지 못했다.)

사용:
  python tools/export_wesad_replay.py --pkl <WESAD>/S7/S7.pkl
  python tools/export_wesad_replay.py --pkl <S7.pkl> --segment baseline:401:180 --segment stress:3127:180
"""
import argparse
import json
import math
import pickle
from pathlib import Path

RATES = {"bvp": 64, "acc": 32, "eda": 4}
DEFAULT_SEGMENTS = ["baseline:401:180", "stress:3127:180"]
DEFAULT_OUT = Path(__file__).resolve().parent.parent / "wear/src/main/assets/wesad_demo.json"


def parse_segment(text):
    label, start, seconds = text.split(":")
    return label, int(start), int(seconds)


def finite(values):
    return all(math.isfinite(v) for v in values)


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--pkl", required=True, help="WESAD S<번호>.pkl (신뢰할 수 있는 원본 파일만)")
    ap.add_argument("--segment", action="append", help="label:startSecond:seconds (여러 번 지정 가능)")
    ap.add_argument("--out", default=str(DEFAULT_OUT))
    args = ap.parse_args()
    segments = [parse_segment(s) for s in (args.segment or DEFAULT_SEGMENTS)]

    with open(args.pkl, "rb") as f:
        data = pickle.load(f, encoding="latin1")
    wrist = data["signal"]["wrist"]
    bvp, acc, eda = wrist["BVP"], wrist["ACC"], wrist["EDA"]
    available = min(len(bvp) // 64, len(acc) // 32, len(eda) // 4)

    batches = []
    for label, start, seconds in segments:
        if start < 0 or seconds <= 0 or start + seconds > available:
            raise SystemExit(f"구간 범위 오류: {label} {start}+{seconds} > {available}초")
        for s in range(start, start + seconds):
            b = [float(v) for v in bvp[s * 64:(s + 1) * 64].reshape(-1)]
            a = [[float(r[0]), float(r[1]), float(r[2])] for r in acc[s * 32:(s + 1) * 32]]
            e = [float(v) for v in eda[s * 4:(s + 1) * 4].reshape(-1)]
            if not (finite(b) and finite(e) and all(finite(r) for r in a)):
                raise SystemExit(f"NaN/Infinity 포함: {label} {s}초")
            batches.append({"bvp": b, "acc": a, "eda": e})

    out = {
        "schemaVersion": 1,
        "sourceType": "WESAD_REPLAY",
        "subjectId": str(data["subject"]),
        "sampleRatesHz": RATES,
        "segments": [{"label": l, "sourceStartSecond": st, "seconds": sec} for l, st, sec in segments],
        "batches": batches,
    }
    path = Path(args.out)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(out, separators=(",", ":"), allow_nan=False), encoding="utf-8")
    print(f"{path} : {len(batches)}개 배치, {path.stat().st_size // 1024}KB")


if __name__ == "__main__":
    main()
