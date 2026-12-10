-- #802 철학자 유형·성향 그래프 개인 계산 결과 (PRD v1.1)
--
-- 운영은 ddl-auto: update 로 서버 배포 때 테이블이 만들어진다. 이 파일은 기록용이다.
-- 사용자마다 1행. 일반 배틀 사후투표 전체로 다시 계산한 값을 덮어쓴다 (원본 투표·태그는 건드리지 않음).
-- 축마다 기준 방향(원칙·이성·개인·변화·내면·이상)과 반대 방향(결과·감성·관계·전통·구조·현실) 수를 저장하고,
-- 화면 비율은 기준 / (기준 + 반대) × 100 (기록 없으면 50).

CREATE TABLE IF NOT EXISTS user_philosopher_results (
    id                    BIGSERIAL PRIMARY KEY,
    created_at            TIMESTAMP,
    updated_at            TIMESTAMP,
    user_id               BIGINT      NOT NULL UNIQUE REFERENCES users (id),
    valid_count           INTEGER     NOT NULL,
    philosopher_type      VARCHAR(255),
    top_philosopher_type  VARCHAR(255),
    principle_count       INTEGER     NOT NULL,
    result_count          INTEGER     NOT NULL,
    reason_count          INTEGER     NOT NULL,
    emotion_count         INTEGER     NOT NULL,
    individual_count      INTEGER     NOT NULL,
    relation_count        INTEGER     NOT NULL,
    change_count          INTEGER     NOT NULL,
    tradition_count       INTEGER     NOT NULL,
    inner_count           INTEGER     NOT NULL,
    structure_count       INTEGER     NOT NULL,
    ideal_count           INTEGER     NOT NULL,
    reality_count         INTEGER     NOT NULL,
    similarity_off_reason VARCHAR(50),
    algorithm_version     VARCHAR(20) NOT NULL,
    calibration_version   VARCHAR(20) NOT NULL,
    calculated_at         TIMESTAMP   NOT NULL
);
