#!/bin/zsh
# 부하 테스트 전용 로컬 서버 실행.
# - 로컬 도커 Postgres 안의 별도 DB(picke_loadtest)를 쓴다. 기존 로컬 테스트 계정 DB 는 건드리지 않는다.
# - Hibernate 세션 통계를 켜서 요청(세션)마다 실행된 JDBC 문 개수를 로그로 남긴다.
# - 외부 AI·TTS 키와 리포트 스케줄러를 꺼서 측정 중 과금·외부 호출이 생기지 않게 한다.
# 사용: docker compose up -d db 후 scripts/loadtest/run_loadtest_server.sh
set -e
cd "$(dirname "$0")/../.."
set -a; source ./.env; set +a

LOADTEST_DB="${LOADTEST_DB:-picke_loadtest}"
docker exec pique-postgres-db psql -U "$DB_USER" -d postgres -tAc \
  "select 1 from pg_database where datname='${LOADTEST_DB}'" | grep -q 1 \
  || docker exec pique-postgres-db psql -U "$DB_USER" -d postgres -c "create database ${LOADTEST_DB}"

# FirebaseConfig 가 시작 시 서비스 계정을 읽으므로, 로컬 전용 가짜 서비스 계정을 만든다(푸시는 보내지 않음).
FAKE_FCM="${TMPDIR:-/tmp}/picke-loadtest-fcm.json"
if [ ! -f "$FAKE_FCM" ]; then
  KEY=$(openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 2>/dev/null | awk '{printf "%s\\n", $0}')
  cat > "$FAKE_FCM" <<EOF
{"type":"service_account","project_id":"picke-loadtest","private_key_id":"loadtest","private_key":"${KEY}","client_email":"loadtest@picke-loadtest.iam.gserviceaccount.com","client_id":"0","token_uri":"https://oauth2.googleapis.com/token"}
EOF
fi

export DB_URL="jdbc:postgresql://localhost:${DB_PORT:-5432}/${LOADTEST_DB}"
export FCM_CREDENTIALS_S3_KEY=""
export FCM_CREDENTIALS_PATH="$FAKE_FCM"
export OPENAI_API_KEY="" GEMINI_API_KEY="" ELEVENLABS_API_KEY="" FISHAUDIO_API_KEY=""
export CLASS_REPORT_SCHEDULER_ENABLED=false
# 환경변수 이름은 밑줄이 점으로 바뀌고 소문자가 되므로 정확한 키는 JSON 으로 넘긴다
export SPRING_APPLICATION_JSON='{"spring.jpa.properties.hibernate.generate_statistics":true,"logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener":"INFO","logging.level.com.swyp.picke.domain.oauth.jwt.JwtFilter":"WARN"}'

echo "DB_URL=${DB_URL}"
exec ./gradlew bootRun
