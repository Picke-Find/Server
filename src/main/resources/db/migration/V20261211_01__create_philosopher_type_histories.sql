-- #804 철학자 유형 변경 이력 (PRD v1.1 7장)
--
-- 운영은 ddl-auto: update 로 서버 배포 때 테이블이 만들어진다. 이 파일은 기록용이다.
-- 저장된 유형이 바뀔 때마다 1행 (처음 공개는 before NULL, 5개 미만 잠금은 after NULL).
-- 앱 내 알림(notifications.detail_code = 'PHILOSOPHER_TYPE_CHANGED', reference_id = 이 테이블 id)은 A → B 변경에만 1건.

CREATE TABLE IF NOT EXISTS philosopher_type_histories (
    id                  BIGSERIAL PRIMARY KEY,
    created_at          TIMESTAMP,
    updated_at          TIMESTAMP,
    user_id             BIGINT       NOT NULL REFERENCES users (id),
    before_type         VARCHAR(255),
    after_type          VARCHAR(255),
    trigger_type        VARCHAR(20)  NOT NULL,
    valid_count         INTEGER      NOT NULL,
    algorithm_version   VARCHAR(20)  NOT NULL,
    calibration_version VARCHAR(20)  NOT NULL,
    notified_at         TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_philosopher_type_histories_user ON philosopher_type_histories (user_id);

