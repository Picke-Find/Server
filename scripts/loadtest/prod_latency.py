#!/usr/bin/env python3
"""
운영 응답 시간을 외부에서 가볍게 잰다 (리전 이동 효과 비교용). 부하는 걸지 않고 순차 요청만 보낸다.

- server_wait = TTFB - pretransfer: TLS 연결 이후 첫 바이트까지. 엣지→앱 왕복 + 서버 처리 시간.
- connect: 클라이언트→엣지 TCP 연결 시간(클라이언트 위치에 따라 다름).
- /home 과 DB 를 거치지 않는 403 응답의 server_wait 차이가 홈의 DB·처리 시간이다.

사용: python3 scripts/loadtest/prod_latency.py <라벨> [요청 수, 기본 50]
결과: scripts/loadtest/results/<라벨>/prod-latency.md
"""
import pathlib
import statistics
import subprocess
import sys
from datetime import datetime

BASE = "https://picke.store"
TARGETS = {
    "home": "/api/v1/home",
    "no-db(403)": "/api/v1/resources/__none__",
}


def measure(url):
    out = subprocess.run(["curl", "-s", "-o", "/dev/null", "-w",
                          "%{http_code} %{time_connect} %{time_pretransfer} %{time_starttransfer} %{time_total}", url],
                         capture_output=True, text=True, timeout=30).stdout.split()
    code, connect, pre, ttfb, total = out[0], *map(float, out[1:])
    return code, connect * 1000, (ttfb - pre) * 1000, total * 1000


def pct(values, p):
    values = sorted(values)
    return values[min(len(values) - 1, int(len(values) * p))]


def main():
    label = sys.argv[1]
    n = int(sys.argv[2]) if len(sys.argv) > 2 else 50
    out_dir = pathlib.Path(__file__).parent / "results" / label
    out_dir.mkdir(parents=True, exist_ok=True)

    edge = subprocess.run(["curl", "-sI", BASE + TARGETS["home"]], capture_output=True, text=True).stdout
    edge = next((line.split(":", 1)[1].strip() for line in edge.splitlines()
                 if line.lower().startswith("x-railway-edge")), "?")

    rows = {}
    for name, path in TARGETS.items():
        measure(BASE + path)  # 예열
        samples = [measure(BASE + path) for _ in range(n)]
        codes = sorted({s[0] for s in samples})
        waits = [s[2] for s in samples]
        rows[name] = dict(codes=",".join(codes), connect=statistics.median(s[1] for s in samples),
                          p50=statistics.median(waits), p90=pct(waits, 0.9), min=min(waits),
                          total=statistics.median(s[3] for s in samples))

    lines = [f"측정: {datetime.now():%Y-%m-%d %H:%M} / 요청 {n}회씩 순차 / 엣지 {edge}", "",
             "| 대상 | 상태 | 클라이언트→엣지 연결 p50 | 서버 대기 p50 | 서버 대기 p90 | 서버 대기 최소 | 전체 p50 |",
             "|---|---|---|---|---|---|---|"]
    for name, r in rows.items():
        lines.append(f"| {name} | {r['codes']} | {r['connect']:.0f}ms | {r['p50']:.0f}ms | {r['p90']:.0f}ms | "
                     f"{r['min']:.0f}ms | {r['total']:.0f}ms |")
    diff = rows["home"]["p50"] - rows["no-db(403)"]["p50"]
    lines += ["", f"홈의 DB·처리 시간(서버 대기 p50 차이): 약 {diff:.0f}ms",
              f"엣지→앱 왕복 추정(no-db 서버 대기 최소): 약 {rows['no-db(403)']['min']:.0f}ms"]
    text = "\n".join(lines)
    (out_dir / "prod-latency.md").write_text(text + "\n")
    print(text)


if __name__ == "__main__":
    main()
