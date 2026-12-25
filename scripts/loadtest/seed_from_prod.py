#!/usr/bin/env python3
"""
부하 테스트 전용 로컬 DB(picke_loadtest)에 운영 규모의 데이터를 만든다.

- 콘텐츠(배틀·선택지·태그·퀴즈·투표 콘텐츠)는 운영 DB 에서 읽기 전용으로 그대로 복사한다.
- 사용자 데이터(프로필·투표·관점·댓글)는 배틀·선택지·작성 시각·상태 등 분포는 운영과 같게 두고,
  사용자는 같은 ID 의 가짜 계정(lt_<id>)으로, 닉네임·본문은 더미로, 공유 키는 비운다. 개인정보는 가져오지 않는다.
- 클래스 소속(class_id)은 비운다. 홈·추천 측정 범위가 아니다.

준비: scripts/loadtest/run_loadtest_server.sh 로 서버를 한 번 띄워 스키마를 만든 뒤 실행한다.
사용: python3 scripts/loadtest/seed_from_prod.py
운영 접속 정보는 .env.prod 의 DB_URL·DB_USER·DB_PASSWORD 를 읽고, 운영 세션은 read-only 로 연다.
"""
import os
import pathlib
import re
import subprocess
import sys
import time

ROOT = pathlib.Path(__file__).resolve().parents[2]
LOCAL_CONTAINER = "pique-postgres-db"
LOCAL_DB = os.environ.get("LOADTEST_DB", "picke_loadtest")

# 운영에서 그대로 복사하는 콘텐츠 테이블 (FK 순서)
CONTENT_TABLES = [
    "tags",
    "battles",
    "battle_options",
    "battle_tags",
    "battle_option_tags",
    "quizzes",
    "quiz_options",
    "quiz_tags",
    "quiz_option_value_tags",
    "poll_contents",
    "poll_options",
    "poll_tags",
    "poll_option_value_tags",
]

# 사용자 데이터: 컬럼별로 운영 값 대신 넣을 식
USER_DATA_TABLES = {
    "user_profiles": {"nickname": "'lt_' || user_id", "recap_share_key": "NULL"},
    "votes": {"class_id": "NULL"},
    "perspectives": {"class_id": "NULL", "content": "'부하 테스트 관점 ' || id"},
    "perspective_comments": {"class_id": "NULL", "content": "'부하 테스트 댓글 ' || id"},
}


def read_env(path):
    env = {}
    for line in path.read_text().splitlines():
        m = re.match(r"^\s*([A-Z_]+)\s*=\s*(.*)\s*$", line)
        if m:
            env[m.group(1)] = m.group(2).strip().strip("'\"")
    return env


def prod_env():
    env = read_env(ROOT / ".env.prod")
    m = re.match(r"jdbc:postgresql://([^:/]+):(\d+)/(\w+)", env["DB_URL"])
    host, port, db = m.groups()
    out = dict(os.environ)
    out.update(PGHOST=host, PGPORT=port, PGDATABASE=db, PGUSER=env["DB_USER"],
               PGPASSWORD=env["DB_PASSWORD"], PGCONNECT_TIMEOUT="15",
               PGOPTIONS="-c default_transaction_read_only=on -c statement_timeout=60000")
    return out


LOCAL_USER = read_env(ROOT / ".env")["DB_USER"]
PROD_ENV = prod_env()


def retry(fn, what, attempts=3):
    """운영 DB 는 공개 프록시를 거쳐 가끔 접속이 걸리거나 끊기므로 몇 번 다시 시도한다"""
    for attempt in range(1, attempts + 1):
        try:
            return fn()
        except (subprocess.CalledProcessError, subprocess.TimeoutExpired) as e:
            detail = (getattr(e, "stderr", None) or b"")
            detail = detail.decode() if isinstance(detail, bytes) else detail
            print(f"  {what}: 실패 {attempt}/{attempts} {detail.strip()[:200]}", flush=True)
            if attempt == attempts:
                raise
            time.sleep(3 * attempt)


def prod(sql):
    return retry(lambda: subprocess.run(["psql", "-X", "-v", "ON_ERROR_STOP=1", "-tA", "-c", sql],
                                        env=PROD_ENV, check=True, capture_output=True, text=True,
                                        timeout=120).stdout, "운영 조회")


def local(sql):
    return subprocess.run(["docker", "exec", "-i", LOCAL_CONTAINER, "psql", "-X", "-v", "ON_ERROR_STOP=1",
                           "-U", LOCAL_USER, "-d", LOCAL_DB, "-tA", "-c", sql],
                          check=True, capture_output=True, text=True).stdout


def columns(run, table):
    rows = run(f"select column_name from information_schema.columns "
               f"where table_schema='public' and table_name='{table}' order by ordinal_position")
    return [r for r in rows.split() if r]


def copy_table(table, overrides=None):
    overrides = overrides or {}
    prod_cols = set(columns(prod, table))
    cols = [c for c in columns(local, table) if c in prod_cols]
    if not cols:
        print(f"  {table}: 건너뜀 (운영 또는 로컬에 없음)")
        return
    select = ", ".join(overrides.get(c, f'"{c}"') for c in cols)
    col_list = ", ".join(f'"{c}"' for c in cols)
    def attempt():
        local(f"delete from {table}")
        dump = subprocess.run(["psql", "-X", "-v", "ON_ERROR_STOP=1", "-c",
                               f"\\copy (select {select} from {table} order by id) to stdout with csv"],
                              env=PROD_ENV, check=True, capture_output=True, timeout=300)
        subprocess.run(["docker", "exec", "-i", LOCAL_CONTAINER, "psql", "-X", "-v", "ON_ERROR_STOP=1",
                        "-U", LOCAL_USER, "-d", LOCAL_DB, "-c", f"\\copy {table} ({col_list}) from stdin with csv"],
                       input=dump.stdout, check=True, capture_output=True, timeout=300)

    retry(attempt, f"{table} 복사")
    print(f"  {table}: {local(f'select count(*) from {table}').strip()}행", flush=True)


def has_id(table):
    return "id" in columns(local, table)


def main():
    tables = CONTENT_TABLES + list(USER_DATA_TABLES)
    existing = [t for t in tables if columns(local, t)]
    if "battles" not in existing:
        sys.exit("로컬 picke_loadtest 에 스키마가 없습니다. run_loadtest_server.sh 로 서버를 먼저 띄우세요.")

    print("1) 로컬 부하 테스트 DB 비우기")
    local("truncate " + ", ".join(existing + ["users"]) + " restart identity cascade")

    print("2) 가짜 사용자 만들기 (운영 사용자 ID 만 사용)")
    ids = prod("select id from users")
    user_ids = sorted(int(x) for x in ids.split())
    values = ",".join(f"({i}, now(), now(), 0, 'lt_{i}', 'USER', 'ACTIVE', 'LT{i}')" for i in user_ids)
    local("insert into users (id, created_at, updated_at, credit, nickname, role, status, user_tag) values " + values)
    print(f"  users: {len(user_ids)}명")

    print("3) 콘텐츠 복사")
    for table in CONTENT_TABLES:
        copy_table(table)

    print("4) 사용자 데이터 복사 (닉네임·본문 더미, 클래스 제외)")
    for table, overrides in USER_DATA_TABLES.items():
        copy_table(table, overrides)

    print("5) 시퀀스 맞추기")
    for table in existing + ["users"]:
        if has_id(table):
            local(f"select setval(pg_get_serial_sequence('{table}', 'id'), "
                  f"coalesce((select max(id) from {table}), 0) + 1, false)")
    print("완료")


if __name__ == "__main__":
    main()
