-- #796 기존 탈퇴 회원의 닉네임·회원 태그·리캡 공유 키 정리
--
-- 이용약관 9조·개인정보 처리방침 10조: 탈퇴 시 기존 계정과의 연결정보를 제거하고 개인정보를 지체 없이 파기한다.
-- 서버(#796)는 이제 탈퇴할 때 같은 처리를 한다. 이 SQL 은 그 전에 탈퇴한 회원을 같은 상태로 맞춘다.
--   - users.nickname, user_profiles.nickname → 탈퇴 표시 이름(UserService.WITHDRAWN_NICKNAME, "떠난 사유자")
--   - users.user_tag → 'deleted_' || id (User.WITHDRAWN_TAG_PREFIX)
--   - user_profiles.recap_share_key → NULL (공유 링크 끊기)
-- 원래 닉네임·태그는 남기지 않으므로 되돌리는 SQL 은 없다. 서버 배포(#796) 후에 실행한다.
--
-- 대상 (2026-12-10 운영 확인): 탈퇴 회원 42명, 프로필 42개, 남아 있는 공유 키 4개. 'deleted_' 로 시작하는 기존 태그 없음.

-- 0) 확인: 42 / 42 / 4 / 0
SELECT
  (SELECT count(*) FROM users WHERE status = 'DELETED') AS deleted_users,
  (SELECT count(*) FROM user_profiles p JOIN users u ON u.id = p.user_id WHERE u.status = 'DELETED') AS profiles,
  (SELECT count(*) FROM user_profiles p JOIN users u ON u.id = p.user_id
    WHERE u.status = 'DELETED' AND p.recap_share_key IS NOT NULL) AS share_keys,
  (SELECT count(*) FROM users WHERE user_tag LIKE 'deleted\_%' AND status <> 'DELETED') AS tag_conflicts;

BEGIN;

-- 1) 회원 행: 42 rows
UPDATE users
   SET nickname = '떠난 사유자',
       user_tag = 'deleted_' || id
 WHERE status = 'DELETED'
   AND user_tag <> 'deleted_' || id;

-- 2) 프로필: 42 rows
UPDATE user_profiles p
   SET nickname = '떠난 사유자',
       recap_share_key = NULL
  FROM users u
 WHERE u.id = p.user_id
   AND u.status = 'DELETED';

-- 3) 확인: 남은 원래 태그 0 / 남은 공유 키 0
SELECT
  (SELECT count(*) FROM users WHERE status = 'DELETED' AND user_tag <> 'deleted_' || id) AS tags_left,
  (SELECT count(*) FROM user_profiles p JOIN users u ON u.id = p.user_id
    WHERE u.status = 'DELETED' AND p.recap_share_key IS NOT NULL) AS share_keys_left;

COMMIT;
