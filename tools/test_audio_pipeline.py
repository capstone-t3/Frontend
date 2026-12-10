# -*- coding: utf-8 -*-
"""
녹음 파일 하나로 서버의 "감지 → 녹음 업로드 → 상황 요약 → 대응 가이드" 흐름을 끝까지 확인한다.
폰 앱이 부르는 API 순서를 그대로 따른다 (AppViewModel.answerAlert / watchSituation / requestCandidates).

  1. 관찰 세션 시작          POST  /children/{childId}/sessions
  2. (녹음 길이만큼 대기)      녹음 구간은 [세션 시작, 감지 시각] 안이어야 서버가 받음
  3. 감지 이벤트 생성         POST  /sessions/{sid}/events
  4. 녹음 업로드              POST  /events/{eid}/audio/recordings   (워치 녹음과 같은 방식)
  5. "힘들어 보여요"          POST  /events/{eid}/confirmation
  6. 음성 인식 끝나면 상황 요약 POST  /events/{eid}/audio/situation
  7. 상황 확인 → 가이드 생성   POST  /events/{eid}/context/confirmation, /events/{eid}/guidance
  8. 세션 종료               PATCH /children/{childId}/sessions/{sid}/end

사용 (프로젝트 루트):
  python tools/test_audio_pipeline.py "C:/.../금쪽이.m4a" [--child 12] [--server http://15.164.149.159:8080]
      [--context "가이드가 보류되면 보낼 보호자 설명"]
결과 전체(JSON)는 --out 경로(기본: 녹음 파일 옆 <이름>_result.json)에 저장한다.
"""
import argparse
import json
import os
import struct
import sys
import time
from datetime import datetime, timedelta, timezone

import requests

POLL_S = 3


def m4a_duration_s(path):
    """mp4 의 오디오 트랙 mdhd 에서 길이(초). 실패하면 None"""
    d = open(path, "rb").read()

    def walk(off, end):
        while off + 8 <= end:
            size, typ = struct.unpack(">I4s", d[off:off + 8])
            h = 8
            if size == 1:
                size, h = struct.unpack(">Q", d[off + 8:off + 16])[0], 16
            if size == 0:
                size = end - off
            if typ in (b"moov", b"trak", b"mdia"):
                r = walk(off + h, off + size)
                if r:
                    return r
            if typ == b"mdhd":
                v = d[off + h]
                ts, du = (struct.unpack(">II", d[off + h + 12:off + h + 20]) if v == 0
                          else struct.unpack(">IQ", d[off + h + 20:off + h + 32]))
                return du / ts
            off += size
        return None

    try:
        return walk(0, len(d))
    except Exception:
        return None


def iso(dt):
    return dt.astimezone(timezone.utc).isoformat(timespec="milliseconds").replace("+00:00", "Z")


class Api:
    def __init__(self, base):
        self.base = base.rstrip("/") + "/"
        self.s = requests.Session()

    def call(self, method, path, ok=(200, 201, 202, 204), **kw):
        r = self.s.request(method, self.base + path, timeout=kw.pop("timeout", 120), **kw)
        if r.status_code not in ok:
            raise RuntimeError(f"{method} {path} → {r.status_code} {r.text[:500]}")
        return r.json() if r.content else None


def log(msg):
    print(f"[{datetime.now():%H:%M:%S}] {msg}", flush=True)


def guidance(api, eid, sit, timeout, regenerate=False):
    """상황 확인 → 가이드 생성 → READY/WITHHELD 까지 대기 (앱 requestCandidates 와 같은 순서)"""
    if sit.get("insufficientInformation"):
        return api.call("GET", f"events/{eid}/guidance", ok=(200, 404))
    if sit.get("confirmation") == "PENDING" and sit.get("status") == "COMPLETED":
        api.call("POST", f"events/{eid}/context/confirmation", json={"situationId": sit["id"], "matches": True},
                 ok=(200, 201, 409))
        log("상황 '맞아요' 확인")
    g = None
    for attempt in range(2):
        try:
            g = api.call("POST", f"events/{eid}/guidance", params={"regenerate": regenerate or attempt > 0},
                         ok=(200, 201, 202, 409), timeout=90)
        except requests.Timeout:
            g = None  # 생성이 오래 걸려도 서버는 계속 만들고 있음 → 조회로 확인
        except RuntimeError as e:
            # 서버 가이드 생성(RAG·LLM)이 가끔 일시적으로 502 → 앱처럼 한 번 더 시도
            if attempt == 0 and " → 5" in str(e):
                log(f"가이드 생성 요청 실패 ({str(e)[:60]}) → 다시 시도")
                continue
            raise
        log("대응 가이드 생성 요청")
        deadline = time.time() + timeout
        while time.time() < deadline and not (g and g.get("status") in ("READY", "WITHHELD")):
            time.sleep(POLL_S)
            g = api.call("GET", f"events/{eid}/guidance", ok=(200, 404))
            gen = api.call("GET", f"events/{eid}/guidance/generation", ok=(200, 404)) or {}
            if gen.get("status") == "FAILED":
                log(f"가이드 생성 실패({gen.get('failureCode')})")
                g = None
                break
        if g and g.get("status") in ("READY", "WITHHELD"):
            break
    return g


def print_guidance(g):
    g = g or {}
    print("=" * 70)
    print(f"■ 대응 가이드 (status={g.get('status')})")
    if g.get("summary"):
        print(g["summary"])
    for i, c in enumerate(g.get("candidates") or [], 1):
        print(f"\n  {i}. {c.get('title')}")
        print(f"     {c.get('description')}")
        if c.get("applicableWhen"):
            print(f"     적용 조건: {c['applicableWhen']}")
        for src in c.get("sources") or []:
            print(f"     - 출처: {src.get('title')}")
    if g.get("withheldReason"):
        print(f"\n보류 사유: {g['withheldReason']}")
    bs = g.get("basicSupport")
    if bs:
        print(f"\n■ 기본 대응: {bs.get('title')}")
        for x in bs.get("actions") or []:
            print(f"  - {x}")
    plan = g.get("actionPlan") or {}
    if plan.get("actions") or plan.get("say"):
        print("\n■ 행동 계획")
        if plan.get("possibleCause"):
            print(f"  추정 원인: {plan['possibleCause']}")
        for x in plan.get("actions") or []:
            print(f"  - {x}")
        if plan.get("say"):
            print(f"  이렇게 말해 보세요: {plan['say']}")
    for q in g.get("questions") or []:
        print(f"  ? {q}")
    print("=" * 70)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("audio")
    ap.add_argument("--child", type=int, default=12)
    ap.add_argument("--server", default="http://15.164.149.159:8080")
    ap.add_argument("--out")
    ap.add_argument("--context", help="가이드가 보류되면 보낼 보호자 설명 (앱 08 화면 '정보 더 넣기')")
    ap.add_argument("--timeout", type=int, default=420, help="단계별 최대 대기(초)")
    a = ap.parse_args()

    dur = m4a_duration_s(a.audio)
    if not dur:
        sys.exit("녹음 길이를 읽지 못했어요 (m4a 만 지원)")
    log(f"녹음 {os.path.basename(a.audio)}: {dur:.1f}초")
    api = Api(a.server)
    result = {"audio": a.audio, "durationS": dur, "childId": a.child}

    # 1. 세션
    ses = api.call("POST", f"children/{a.child}/sessions")
    sid = ses["sessionId"]
    t0 = datetime.now(timezone.utc)
    result["sessionId"] = sid
    log(f"세션 {sid} 시작 (서버 startedAt={ses.get('startedAt')})")

    try:
        # 2. 녹음 길이만큼 기다림 (녹음 구간 = 세션 시작 + 2초 ~ + 2초 + 길이)
        rec_start = t0 + timedelta(seconds=2)
        rec_end = rec_start + timedelta(seconds=dur)
        wait = (rec_end - datetime.now(timezone.utc)).total_seconds() + 2
        log(f"녹음 구간이 세션 안에 들어가도록 {wait:.0f}초 대기…")
        time.sleep(max(0, wait))

        # 3. 감지 이벤트
        ev = api.call("POST", f"sessions/{sid}/events", json={"detectedAt": iso(datetime.now(timezone.utc))})
        eid = ev["eventId"]
        result["eventId"] = eid
        log(f"감지 이벤트 {eid} 생성")

        # 4. 업로드
        meta = {"sessionId": sid, "recordingStartedAt": iso(rec_start), "recordingEndedAt": iso(rec_end)}
        with open(a.audio, "rb") as f:
            api.call("POST", f"events/{eid}/audio/recordings", files={
                "file": (f"event_{eid}.m4a", f, "audio/mp4"),
                "metadata": (None, json.dumps(meta), "application/json"),
            })
        log("녹음 업로드 완료")

        # 5. 힘들어 보여요
        api.call("POST", f"events/{eid}/confirmation", json={"confirmation": "DISTRESS_CONFIRMED"})
        log("'힘들어 보여요' 확인 전송")

        # 6. 음성 인식 → 상황 요약
        situation_requests = 0
        deadline = time.time() + a.timeout
        event = None
        last = None
        while time.time() < deadline:
            event = api.call("GET", f"events/{eid}")
            audio = event.get("incidentAudio") or {}
            sit = event.get("situation") or {}
            proc = event.get("aiProcessing") or {}
            state = (audio.get("status"), audio.get("stage"), sit.get("status"), proc.get("status"))
            if state != last:
                log(f"녹음={state[0]}/{state[1]}  상황={state[2]}  AI처리={state[3]}")
                last = state
            if audio.get("status") == "FAILED":
                raise RuntimeError(f"녹음 처리 실패: {audio.get('failureCode')}")
            if sit.get("status") == "COMPLETED":
                break
            failed = proc.get("status") == "FAILED"
            if (not sit or failed) and audio.get("status") == "COMPLETED" and \
                    (situation_requests == 0 or (failed and situation_requests < 3)):
                if failed:
                    log(f"상황 정리 실패({proc.get('failureCode')}) → 다시 요청")
                situation_requests += 1
                api.call("POST", f"events/{eid}/audio/situation", ok=(200, 201, 202, 409))
                log("상황 요약 요청")
            time.sleep(POLL_S)
        else:
            raise RuntimeError("상황 요약 대기 시간 초과")

        result["event"] = event
        audio = event["incidentAudio"]
        sit = event["situation"]
        print("\n" + "=" * 70)
        print("■ 음성 인식(전사)")
        print((audio.get("transcript") or "(없음)").strip())
        print("\n■ 상황 요약")
        print(json.dumps(sit.get("guardianSummary"), ensure_ascii=False, indent=2))
        if sit.get("insufficientInformation"):
            print(f"\n※ 정보 부족 판정: {sit.get('insufficiencyReason')}")
        env = audio.get("environmentalAudio")
        if env:
            print("\n■ 환경음")
            print(json.dumps(env, ensure_ascii=False)[:800])
        hl = audio.get("audioHighlight") or sit.get("audioHighlight")
        if hl:
            print("\n■ 하이라이트")
            print(json.dumps(hl, ensure_ascii=False)[:800])
        print("=" * 70 + "\n")

        # 7. 가이드
        g = guidance(api, eid, sit, a.timeout)
        # 가이드가 보류되면 앱의 08 "정보 더 넣기" 처럼 보호자 설명을 보내고 다시 정리·생성
        if a.context and (g or {}).get("status") != "READY":
            print_guidance(g)
            log(f"보호자 설명 전송: {a.context}")
            event = api.call("PATCH", f"events/{eid}/context", json={"guardianContext": a.context})
            deadline = time.time() + a.timeout
            while time.time() < deadline:
                sit = event.get("situation") or {}
                if sit.get("status") not in ("WAITING_CONFIRMATION", "QUEUED", "PROCESSING"):
                    break
                time.sleep(POLL_S)
                event = api.call("GET", f"events/{eid}")
            result["eventAfterContext"] = event
            print("\n■ 보호자 설명 반영 후 상황 요약")
            print(json.dumps(sit.get("guardianSummary"), ensure_ascii=False, indent=2))
            if sit.get("insufficientInformation"):
                print(f"※ 정보 부족 판정: {sit.get('insufficiencyReason')}")
            g = guidance(api, eid, sit, a.timeout, regenerate=True)
        result["guidance"] = g
        print_guidance(g)
    finally:
        try:
            api.call("PATCH", f"children/{a.child}/sessions/{sid}/end")
            log(f"세션 {sid} 종료")
        except Exception as e:
            log(f"세션 종료 실패: {e}")
        out = a.out or os.path.splitext(a.audio)[0] + "_result.json"
        with open(out, "w", encoding="utf-8") as f:
            json.dump(result, f, ensure_ascii=False, indent=2)
        log(f"전체 결과: {out}")


if __name__ == "__main__":
    main()
