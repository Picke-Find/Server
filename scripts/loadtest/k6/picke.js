// 픽케 부하 테스트 시나리오.
// SCENARIO: home(비로그인 홈) | recommend(추천, 로그인) | auth(가벼운 인증 API, 인증 필터 비용 확인)
// VUS, DURATION 으로 동시 사용자 수와 시간을 정한다. 결과 요약은 SUMMARY 경로에 JSON 으로 남긴다.
// 실행은 scripts/loadtest/run_k6.sh 를 쓴다.
import http from 'k6/http';
import { check } from 'k6';

const BASE_URL = __ENV.BASE_URL || 'http://host.docker.internal:8080';
const SCENARIO = __ENV.SCENARIO || 'home';
const TOKENS = __ENV.TOKENS_FILE ? JSON.parse(open(__ENV.TOKENS_FILE)) : [];
const BATTLE_IDS = (__ENV.BATTLE_IDS || '').split(',').filter(Boolean);

export const options = {
  vus: Number(__ENV.VUS || 1),
  duration: __ENV.DURATION || '30s',
  summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
  thresholds: { checks: ['rate>0.99'] },
};

function authHeaders() {
  if (TOKENS.length === 0) throw new Error('TOKENS_FILE 이 필요합니다');
  const token = TOKENS[(__VU - 1) % TOKENS.length];
  return { headers: { Authorization: `Bearer ${token}` } };
}

export default function () {
  let res;
  if (SCENARIO === 'home') {
    res = http.get(`${BASE_URL}/api/v1/home`);
  } else if (SCENARIO === 'recommend') {
    const battleId = BATTLE_IDS[(__VU + __ITER) % BATTLE_IDS.length];
    res = http.get(`${BASE_URL}/api/v1/battles/${battleId}/recommendations/interesting`, authHeaders());
  } else if (SCENARIO === 'auth') {
    res = http.get(`${BASE_URL}/api/v1/notifications/unread`, authHeaders());
  } else {
    throw new Error(`알 수 없는 SCENARIO: ${SCENARIO}`);
  }
  check(res, { 'status 200': (r) => r.status === 200 });
}

export function handleSummary(data) {
  const out = {};
  if (__ENV.SUMMARY) out[__ENV.SUMMARY] = JSON.stringify(data, null, 2);
  return out;
}
