#!/usr/bin/env python3
"""k6 요약 JSON 들을 표 하나로 모은다. 사용: python3 summarize.py results/<라벨>"""
import json
import pathlib
import sys

out = pathlib.Path(sys.argv[1])
rows = []
for path in sorted(out.glob("*-vus*.json")):
    m = json.loads(path.read_text())["metrics"]
    d = m["http_req_duration"]["values"]
    rows.append((path.stem, m["http_reqs"]["values"]["rate"], d["med"], d["p(95)"], d["p(99)"],
                 m["checks"]["values"]["rate"] * 100))

lines = ["| 시나리오 | RPS | p50 (ms) | p95 (ms) | p99 (ms) | 성공률 |", "|---|---|---|---|---|---|"]
lines += [f"| {n} | {rps:.1f} | {p50:.1f} | {p95:.1f} | {p99:.1f} | {ok:.1f}% |" for n, rps, p50, p95, p99, ok in rows]
table = "\n".join(lines)
(out / "summary.md").write_text(table + "\n")
print(table)
