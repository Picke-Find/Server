#!/bin/zsh
# k6 를 설치하지 않고 도커 이미지로 실행한다. 결과는 scripts/loadtest/results/<라벨>/ 에 남는다.
# 사용: scripts/loadtest/run_k6.sh <라벨>     예) scripts/loadtest/run_k6.sh baseline
#       SCENARIOS="home" scripts/loadtest/run_k6.sh redis-home   # 일부 시나리오만
# 미리 run_loadtest_server.sh 로 서버를 띄우고 seed_from_prod.py 로 데이터를 넣어 둔다.
set -e
cd "$(dirname "$0")"
LABEL="${1:?라벨을 주세요 (예: baseline, redis-home)}"
K6_IMAGE="grafana/k6:0.54.0"
DURATION="${DURATION:-30s}"
OUT="results/${LABEL}"
mkdir -p "$OUT"

python3 -I make_tokens.py 50 > .tokens.json
set -a; source ../../.env; set +a
BATTLE_IDS=$(docker exec pique-postgres-db psql -X -tA -U "$DB_USER" -d picke_loadtest -c \
  "select string_agg(id::text, ',') from (select id from battles where status='PUBLISHED' and deleted_at is null order by id limit 20) b")

run() {  # run <scenario> <vus>
  echo "== $1 / VUS=$2 / $DURATION"
  docker run --rm -i -v "$PWD:/work" -w /work \
    -e SCENARIO="$1" -e VUS="$2" -e DURATION="$DURATION" \
    -e TOKENS_FILE=/work/.tokens.json -e BATTLE_IDS="$BATTLE_IDS" \
    -e SUMMARY="/work/${OUT}/$1-vus$2.json" \
    "$K6_IMAGE" run --quiet k6/picke.js > /dev/null
}

# 예열: JIT·커넥션 풀이 데워지기 전 수치가 섞이지 않게 한 번 돌린다
DURATION=10s run home 5 && rm -f "${OUT}/home-vus5.json"

for scenario in ${=SCENARIOS:-home recommend auth}; do
  run "$scenario" 1
  run "$scenario" 20
done
python3 -I summarize.py "$OUT"
