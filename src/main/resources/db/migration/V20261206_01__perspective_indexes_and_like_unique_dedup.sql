-- #773 관점·댓글 조회 인덱스 추가와 좋아요 테이블 중복 유니크 제약 정리.
-- 인덱스 2개는 엔티티 @Index 로 선언해 배포 시 ddl-auto(update)가 만든다. 아래 1)은 직접 만들 때를 위한 기록이며 재실행해도 안전하다.
-- 2)의 중복 제약 삭제는 ddl-auto 가 하지 않으므로 운영에서 직접 실행한다.
-- 근거(운영 통계 12/6): perspectives 순차 스캔 35,810 / 인덱스 8,376, perspective_comments 순차 스캔 7,339 / 인덱스 26.

-- 0) 실행 전 확인: 좋아요 테이블의 같은 유니크 제약 2개 (SQL 로 만든 *_key, 엔티티가 만든 uk...)
SELECT conrelid::regclass AS table_name, conname, pg_get_constraintdef(oid) AS def
FROM pg_constraint
WHERE conrelid IN ('perspective_likes'::regclass, 'comment_likes'::regclass) AND contype = 'u'
ORDER BY 1, 2;

-- 1) 조회 인덱스 (배포 후 이미 있으면 건너뜀)
CREATE INDEX IF NOT EXISTS idx_perspectives_battle ON perspectives (battle_id);
CREATE INDEX IF NOT EXISTS idx_perspective_comments_perspective ON perspective_comments (perspective_id);

-- 2) 중복 유니크 제약 삭제. 엔티티 @UniqueConstraint 가 만든 uk... 는 남긴다
--    (*_key 를 지워야 ddl-auto 가 다시 만들지 않는다. 같은 컬럼 조합의 유니크 제약이 하나 남으므로 중복 좋아요 방지는 그대로)
ALTER TABLE perspective_likes DROP CONSTRAINT IF EXISTS perspective_likes_perspective_id_user_id_key;
ALTER TABLE comment_likes DROP CONSTRAINT IF EXISTS comment_likes_comment_id_user_id_key;

-- 3) 실행 후 확인: 좋아요 테이블마다 유니크 제약 1개, 인덱스 2개 생성
SELECT conrelid::regclass AS table_name, conname
FROM pg_constraint
WHERE conrelid IN ('perspective_likes'::regclass, 'comment_likes'::regclass) AND contype = 'u'
ORDER BY 1, 2;
SELECT tablename, indexname FROM pg_indexes
WHERE indexname IN ('idx_perspectives_battle', 'idx_perspective_comments_perspective');
