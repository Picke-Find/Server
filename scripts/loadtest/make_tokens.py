#!/usr/bin/env python3
"""
부하 테스트용 access token 을 만든다. 로컬 .env 의 JWT_SECRET 으로 서명하므로 로컬 서버에서만 통한다.
JwtProvider 와 같은 형식(sub=userId, role, iat, exp, HMAC-SHA)이다.

사용: python3 scripts/loadtest/make_tokens.py [사용자 수, 기본 50] > scripts/loadtest/.tokens.json
picke_loadtest DB 의 가짜 사용자(lt_*) 중 투표가 많은 순서로 고른다.
"""
import base64
import hashlib
import hmac
import json
import pathlib
import re
import subprocess
import sys
import time

ROOT = pathlib.Path(__file__).resolve().parents[2]


def read_env(path):
    env = {}
    for line in path.read_text().splitlines():
        m = re.match(r"^\s*([A-Z_]+)\s*=\s*(.*)\s*$", line)
        if m:
            env[m.group(1)] = m.group(2).strip().strip("'\"")
    return env


def b64url(data):
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode()


def make_token(secret_b64, user_id, ttl_seconds=6 * 3600):
    key = base64.b64decode(secret_b64)
    # jjwt Keys.hmacShaKeyFor 는 키 길이로 알고리즘을 고르고, signWith(key) 는 가장 강한 것을 쓴다
    alg, digest = ("HS512", hashlib.sha512) if len(key) >= 64 else \
        ("HS384", hashlib.sha384) if len(key) >= 48 else ("HS256", hashlib.sha256)
    now = int(time.time())
    header = b64url(json.dumps({"alg": alg}).encode())
    payload = b64url(json.dumps({"sub": str(user_id), "role": "USER", "iat": now, "exp": now + ttl_seconds}).encode())
    signature = b64url(hmac.new(key, f"{header}.{payload}".encode(), digest).digest())
    return f"{header}.{payload}.{signature}"


def main():
    count = int(sys.argv[1]) if len(sys.argv) > 1 else 50
    env = read_env(ROOT / ".env")
    rows = subprocess.run(
        ["docker", "exec", "pique-postgres-db", "psql", "-X", "-tA", "-U", env["DB_USER"], "-d", "picke_loadtest", "-c",
         "select u.id from users u left join votes v on v.user_id = u.id "
         f"where u.nickname like 'lt\\_%' group by u.id order by count(v.id) desc, u.id limit {count}"],
        check=True, capture_output=True, text=True).stdout.split()
    print(json.dumps([make_token(env["JWT_SECRET"], int(uid)) for uid in rows]))


if __name__ == "__main__":
    main()
