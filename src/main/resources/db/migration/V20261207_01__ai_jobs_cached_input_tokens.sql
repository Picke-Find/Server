-- #787 AI 호출의 캐시된 입력 토큰 기록
-- 배포 시 ddl-auto(update) 가 컬럼을 자동으로 만든다. 이 파일은 기록용이며, ddl-auto 를 끈 환경에서만 직접 실행한다.
-- input_tokens 중 제공자 캐시로 처리된 몫. 기존 행과 제공자가 알려 주지 않은 작업은 NULL 로 둔다 (0 과 구분).

ALTER TABLE ai_jobs ADD COLUMN IF NOT EXISTS cached_input_tokens integer;

-- 확인: 배포 후 새 작업부터 채워진다
-- SELECT type, count(*) AS jobs, sum(input_tokens) AS input, sum(cached_input_tokens) AS cached,
--        round(100.0 * sum(cached_input_tokens) / nullif(sum(input_tokens), 0), 1) AS cached_pct
-- FROM ai_jobs WHERE cached_input_tokens IS NOT NULL GROUP BY type;
