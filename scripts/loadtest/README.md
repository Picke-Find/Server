# 부하 테스트·성능 측정

Redis 도입(#810~#813)과 리전 이동의 전후 효과를 같은 방법으로 비교하기 위한 스크립트와 기준선이다.

## 무엇으로 비교하나

| 비교 대상 | 주 지표 | 보조 지표 |
|---|---|---|
| Redis 효과 | 요청당 쿼리 수 (`count_queries.sh`), 운영 외부 측정의 "홈 DB·처리 시간" (`prod_latency.py`) | 로컬 k6 (다른 앱을 끈 상태, 여러 회 중앙값) |
| 리전 효과 | 운영 외부 측정의 "엣지→앱 왕복"과 서버 대기 시간 (`prod_latency.py`) | - |

로컬 k6 응답 시간은 개발 머신 상태(다른 앱, 잠자기, 도커 디스크 동기화)에 따라 크게 흔들린다. 수십 ms 차이를 판단하는 근거로 쓰지 않는다.

## 실행 순서

```zsh
# 0) 로컬 Postgres
docker compose up -d db

# 1) 부하 테스트 서버 (별도 DB picke_loadtest, 세션 통계 로그, 외부 AI·TTS 키와 리포트 스케줄러 끔)
scripts/loadtest/run_loadtest_server.sh > /tmp/picke-loadtest.log 2>&1 &

# 2) 운영 규모 시드 (서버를 한 번 띄워 스키마가 생긴 뒤)
python3 -I scripts/loadtest/seed_from_prod.py

# 3) 요청당 쿼리 수
SERVER_LOG=/tmp/picke-loadtest.log scripts/loadtest/count_queries.sh

# 4) 로컬 k6 (도커 이미지 grafana/k6 로 실행, 결과는 results/<라벨>/)
caffeinate -dimsu scripts/loadtest/run_k6.sh <라벨>

# 5) 운영 외부 측정 (순차 요청만, 부하 없음)
python3 -I scripts/loadtest/prod_latency.py <라벨>
```

- 시드는 운영 DB 를 읽기 전용 세션으로 읽는다. 콘텐츠(배틀·선택지·태그·퀴즈·투표 콘텐츠)는 그대로 복사하고,
  사용자 데이터(프로필·투표·관점·댓글)는 분포만 유지한 채 가짜 계정(`lt_<id>`)·더미 닉네임·더미 본문으로 바꾼다.
- 운영 DB 는 공개 프록시를 거쳐 접속이 가끔 끊기므로 시드는 실패 시 3회까지 다시 시도한다.
- 측정 중 맥이 잠자기에 들어가면 수치가 망가진다(서버 로그 `clock leap detected`). `caffeinate` 로 막는다.
- `.tokens.json` 과 k6 원본 JSON 은 커밋하지 않는다.

## 기준선 (Redis 도입 전, 2026-12-23)

### 운영 외부 측정 — us-west2, 순차 50회씩 (`results/prod-us-west2/`)

| 대상 | 서버 대기 p50 | p90 | 최소 | 전체 p50 |
|---|---|---|---|---|
| `/api/v1/home` | 186ms | 195ms | 175ms | 281ms |
| DB 를 거치지 않는 요청(403) | 150ms | 156ms | 142ms | 248ms |

- 엣지(hnd1)→앱 왕복 추정: 약 142ms → 리전 이동으로 줄어드는 부분
- 홈의 DB·처리 시간: 약 36ms → Redis 홈 캐시로 줄어드는 부분 (2026-12-22 측정 약 40ms 와 일치)

### 요청당 쿼리 수 — 로컬, 운영 규모 데이터 (`results/baseline-queries.md`)

| API | 요청당 JDBC 문 | 비고 |
|---|---|---|
| `GET /api/v1/home` | 19 | 비로그인. 배틀 목록 4개 × (목록·선택지·태그) + 신규 배틀 3 + 오늘의 퀴즈·투표. 오늘 트렌딩이 0개라 2개 적음 |
| `GET /api/v1/battles/{id}/recommendations/interesting` | 9~10 | 인증 필터 2 포함. 철학자 유형 계산 여부에 따라 다름 |
| `GET /api/v1/notifications/unread` | 3 | 인증 필터 2(계정 상태 조회, 일일 활동 UPSERT+커밋) + 본 조회 1 |

### 로컬 k6 — 참고용, 3회 중앙값 (범위) (`results/baseline-run2~4/`)

| 시나리오 | RPS | p50 | p95 |
|---|---|---|---|
| home, 동시 1 | 51 (36~80) | 12.3ms (11.5~19.2) | 51.3ms (17.8~67.7) |
| home, 동시 20 | 138 (118~260) | 87.8ms (66.4~117.7) | 192.4ms (129.5~322.0) |
| 추천, 동시 1 | 56 (47~78) | 12.5ms (8.2~12.7) | 42.5ms (25.4~59.9) |
| 추천, 동시 20 | 175 (173~463) | 90.8ms (38.1~92.2) | 251.7ms (69.4~263.0) |
| 인증 API, 동시 1 | 166 (27~392) | 3.7ms (2.2~20.4) | 14.7ms (3.5~76.0) |
| 인증 API, 동시 20 | 386 (146~467) | 21.2ms (11.0~103.5) | 53.6ms (28.6~315.5) |

- 측정 1회차는 도중 맥 잠자기로 버렸다.
- 범위가 넓어 개선 여부 판단에는 쓰지 않는다. 다만 인증 API 의 흔들림은 요청마다 하는 일일 활동 UPSERT+커밋(디스크 동기화) 영향으로, #813 의 근거다.
