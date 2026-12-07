-- #794 탈퇴 회원의 일반 배틀 관점·댓글 다시 보이기
--
-- 탈퇴 정책 변경: 일반 배틀 관점·댓글은 탈퇴 후에도 남기고 작성자를 익명(UserService.WITHDRAWN_NICKNAME)으로 보여 준다.
-- 클래스 글은 지금처럼 숨긴다. 서버 배포(#794) 후에 실행한다. 배포 전에 실행하면 익명 처리 없이 원래 닉네임이 보인다.
--
-- 대상 (2026-12-07 운영 확인): 탈퇴로 숨겨진 일반 배틀(class_id IS NULL) 관점 23개·댓글 9개. 신고 이력 없음.
--   - V20261207_02 로 숨긴 v3.0.0 이전 탈퇴 회원 10명의 관점 21개·댓글 7개
--   - 2026-12-01 탈퇴 회원 1명이 탈퇴할 때 숨겨진 관점 2개(189, 195)·댓글 2개(34, 42)
-- 그 뒤 관리자가 따로 숨긴 글이 섞이지 않도록 조건 대신 id 목록을 쓴다.

-- 0) 확인: 23 / 9 (모두 탈퇴 회원·일반 배틀·숨김 상태)
SELECT
  (SELECT count(*) FROM perspectives p JOIN users u ON u.id = p.user_id
    WHERE p.id IN (4, 14, 26, 28, 31, 42, 56, 61, 87, 90, 91, 187, 189, 190, 193, 195, 199, 202, 205, 206, 209, 210, 215)
      AND u.status = 'DELETED' AND p.class_id IS NULL AND p.status = 'HIDDEN') AS perspectives_to_show,
  (SELECT count(*) FROM perspective_comments c JOIN users u ON u.id = c.user_id
    WHERE c.id IN (11, 13, 26, 30, 34, 35, 36, 39, 42)
      AND u.status = 'DELETED' AND c.class_id IS NULL AND c.hidden = true) AS comments_to_show;

-- 1) 다시 보이기
BEGIN;
UPDATE perspectives SET status = 'PUBLISHED'
 WHERE id IN (4, 14, 26, 28, 31, 42, 56, 61, 87, 90, 91, 187, 189, 190, 193, 195, 199, 202, 205, 206, 209, 210, 215)
   AND class_id IS NULL AND status = 'HIDDEN';
UPDATE perspective_comments SET hidden = false
 WHERE id IN (11, 13, 26, 30, 34, 35, 36, 39, 42)
   AND class_id IS NULL AND hidden = true;
COMMIT;

-- 2) 확인: 0) 을 다시 실행해 0 / 0
