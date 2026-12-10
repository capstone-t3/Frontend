"""
데모 영상에서 기다리는 구간(감지 대기, 로딩)을 빨리 감기해 길이를 줄인다. 빨리 감는 동안 위쪽에 "빨리 감기 ×N" 표시.

사용:
  python tools/demo-speedup.py <입력.mp4> <출력.mp4> 45-218:20 232-244:4 281-323:8
    구간 형식: 시작초-끝초:배속[:q]  (겹치지 않게. q 를 붙이면 "빨리 감기" 표시 없이 빠르게)
    --end 초 : 그 뒤는 잘라낸다
"""
import os
import subprocess
import sys
from pathlib import Path


def find_ffmpeg():
    base = Path(os.environ["LOCALAPPDATA"]) / "Microsoft/WinGet/Packages"
    hits = list(base.glob("Gyan.FFmpeg*/**/bin/ffmpeg.exe"))
    return str(hits[0]) if hits else "ffmpeg"


def main():
    args = sys.argv[1:]
    end = None
    if "--end" in args:
        i = args.index("--end")
        end = float(args[i + 1])
        del args[i:i + 2]
    src, dst, *specs = args
    fast = []
    for s in specs:
        rng, speed, *flag = s.split(":")
        a, b = map(float, rng.split("-"))
        fast.append((a, b, float(speed), "q" not in flag))
    fast.sort()

    # 일반/빨리 감기 구간 목록 (마지막 일반 구간은 끝까지)
    parts, t = [], 0.0
    for a, b, sp, label in fast:
        if a > t:
            parts.append((t, a, 1.0, False))
        parts.append((a, b, sp, label))
        t = b
    if end is None or end > t:
        parts.append((t, end, 1.0, False))

    font = "C\\:/Windows/Fonts/malgunbd.ttf"
    if not Path("C:/Windows/Fonts/malgunbd.ttf").exists():
        font = "C\\:/Windows/Fonts/malgun.ttf"
    chains, labels = [], []
    split = f"[0:v]split={len(parts)}" + "".join(f"[s{i}]" for i in range(len(parts)))
    for i, (a, b, sp, label) in enumerate(parts):
        trim = f"trim=start={a}" + (f":end={b}" if b is not None else "")
        f = f"[s{i}]{trim},setpts=(PTS-STARTPTS)/{sp}"
        if sp != 1.0:
            f += ",fps=30"
        if sp != 1.0 and label:
            text = f"빨리 감기 ×{sp:g}"
            f += (f",drawtext=fontfile='{font}':text='{text}':fontsize=44:fontcolor=white:"
                  "box=1:boxcolor=black@0.55:boxborderw=18:x=(w-text_w)/2:y=30")
        f += f"[p{i}]"
        chains.append(f)
        labels.append(f"[p{i}]")
    graph = ";".join([split] + chains + ["".join(labels) + f"concat=n={len(parts)}:v=1:a=0,format=yuv420p[v]"])
    cmd = [find_ffmpeg(), "-hide_banner", "-loglevel", "error", "-y", "-i", src,
           "-filter_complex", graph, "-map", "[v]", "-r", "30",
           "-c:v", "libx264", "-preset", "veryfast", "-crf", "20", "-movflags", "+faststart", dst]
    subprocess.run(cmd, check=True)
    print("완료:", dst)


if __name__ == "__main__":
    main()
