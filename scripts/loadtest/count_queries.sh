#!/bin/zsh
# API 요청 1건에 실행되는 JDBC 문 개수를 센다. run_loadtest_server.sh 로 띄운 서버의 Hibernate 세션 통계 로그를 읽는다.
# 인증 필터와 컨트롤러가 세션을 따로 열기도 하므로, 요청 1건 동안 찍힌 세션들의 합을 낸다.
# 사용: SERVER_LOG=<서버 로그 경로> scripts/loadtest/count_queries.sh
set -e
cd "$(dirname "$0")"
LOG="${SERVER_LOG:?run_loadtest_server.sh 출력을 저장한 로그 경로를 SERVER_LOG 로 주세요}"
python3 -I make_tokens.py 1 > .tokens.json
TOKEN=$(python3 -I -c "import json;print(json.load(open('.tokens.json'))[0])")
set -a; source ../../.env; set +a
BATTLE_ID=$(docker exec pique-postgres-db psql -X -tA -U "$DB_USER" -d picke_loadtest -c \
  "select id from battles where status='PUBLISHED' and deleted_at is null order by id limit 1")

count() {  # count <경로>
  curl -s -o /dev/null -H "Authorization: Bearer $TOKEN" "http://localhost:8080$1"   # 예열
  sleep 0.5
  local before=$(wc -l < "$LOG")
  local code=$(curl -s -o /dev/null -w "%{http_code}" -H "Authorization: Bearer $TOKEN" "http://localhost:8080$1")
  sleep 1
  local n=$(tail -n +$((before + 1)) "$LOG" | grep -oE "executing [0-9]+ JDBC statements" | grep -oE "[0-9]+" | paste -sd+ - | bc)
  echo "| $1 | $code | ${n:-0} |"
}

count_anon() {  # count_anon <경로> : 토큰 없이
  curl -s -o /dev/null "http://localhost:8080$1"   # 예열
  sleep 0.5
  local before=$(wc -l < "$LOG")
  local code=$(curl -s -o /dev/null -w "%{http_code}" "http://localhost:8080$1")
  sleep 1
  local n=$(tail -n +$((before + 1)) "$LOG" | grep -oE "executing [0-9]+ JDBC statements" | grep -oE "[0-9]+" | paste -sd+ - | bc)
  echo "| $1 (비로그인) | $code | ${n:-0} |"
}

echo "| 경로 | 상태 | 요청당 JDBC 문 |"
echo "|---|---|---|"
count /api/v1/home
count_anon /api/v1/home
count "/api/v1/battles/${BATTLE_ID}/recommendations/interesting"
count /api/v1/notifications/unread
