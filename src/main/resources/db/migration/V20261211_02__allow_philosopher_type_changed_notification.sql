-- #804 알림 종류 PHILOSOPHER_TYPE_CHANGED 허용
--
-- notifications.detail_code 에는 Hibernate 가 처음 만든 CHECK 제약(notifications_detail_code_check)이 있고,
-- ddl-auto: update 는 enum 값이 늘어도 이 제약을 고치지 않는다. 그대로 두면 유형 변경 알림 INSERT 가 실패한다.
-- 2026-12-11 확인: 운영은 8종(DAILY_MESSAGE 포함), 개발은 7종(DAILY_MESSAGE 빠짐).
-- PHILOSOPHER_NOTIFICATION_ENABLED 를 켜기 전에 실행한다. 다시 실행해도 같은 결과다.

-- 0) 확인: 지금 들어 있는 값 중 아래 목록에 없는 값 0
SELECT count(*) AS unknown_codes FROM notifications
 WHERE detail_code NOT IN ('NEW_BATTLE', 'VOTE_RESULT', 'CREDIT_EARNED', 'POLICY_CHANGE', 'PROMOTION',
                           'COMMENT_LIKE', 'NEW_COMMENT', 'DAILY_MESSAGE', 'PHILOSOPHER_TYPE_CHANGED');

BEGIN;

ALTER TABLE notifications DROP CONSTRAINT IF EXISTS notifications_detail_code_check;
ALTER TABLE notifications ADD CONSTRAINT notifications_detail_code_check CHECK (detail_code IN (
    'NEW_BATTLE', 'VOTE_RESULT', 'CREDIT_EARNED', 'POLICY_CHANGE', 'PROMOTION',
    'COMMENT_LIKE', 'NEW_COMMENT', 'DAILY_MESSAGE', 'PHILOSOPHER_TYPE_CHANGED'));

COMMIT;

-- 되돌리기 (유형 변경 알림이 하나도 없을 때만):
-- ALTER TABLE notifications DROP CONSTRAINT notifications_detail_code_check;
-- ALTER TABLE notifications ADD CONSTRAINT notifications_detail_code_check CHECK (detail_code IN (
--     'NEW_BATTLE', 'VOTE_RESULT', 'CREDIT_EARNED', 'POLICY_CHANGE', 'PROMOTION', 'COMMENT_LIKE', 'NEW_COMMENT', 'DAILY_MESSAGE'));
