-- #792 v3.0.0 이전 탈퇴 회원의 관점·댓글 숨김 처리 (운영 실행 완료: 2026-12-07)
--
-- 탈퇴 시 작성한 관점·댓글을 숨기는 처리(#584, UserClassWithdrawalService)는 v3.0.0(2026-11-07) 배포부터 적용되어,
-- 그 전에 탈퇴한 회원(10명, 탈퇴일 2026-04-24 ~ 2026-07-23)의 글이 공개 상태로 남아 있었다.
-- 서버가 탈퇴 시 실행하는 업데이트(PerspectiveRepository·PerspectiveCommentRepository.hideAllByUserId)와 같은 내용을 한 번 적용한다.
-- 대상: 관점 21개(모두 PUBLISHED), 댓글 7개. 좋아요 수·댓글 수 등 집계 값은 탈퇴 처리와 같이 건드리지 않는다.
-- 되돌리기: V20261207_rollback__hide_content_of_users_withdrawn_before_v3.sql

-- 0) 확인: 바뀔 건수 (실행 전 관점 21, 댓글 7)
SELECT
  (SELECT count(*) FROM perspectives p JOIN users u ON u.id = p.user_id
    WHERE u.status = 'DELETED' AND p.status <> 'HIDDEN') AS perspectives_to_hide,
  (SELECT count(*) FROM perspective_comments c JOIN users u ON u.id = c.user_id
    WHERE u.status = 'DELETED' AND c.hidden = false)   AS comments_to_hide;

-- 1) 숨김 처리
BEGIN;
UPDATE perspectives SET status = 'HIDDEN'
 WHERE user_id IN (SELECT id FROM users WHERE status = 'DELETED') AND status <> 'HIDDEN';
UPDATE perspective_comments SET hidden = true
 WHERE user_id IN (SELECT id FROM users WHERE status = 'DELETED') AND hidden = false;
COMMIT;

-- 2) 확인: 0) 을 다시 실행해 둘 다 0
--    실행 후 확인 결과 (2026-12-07): 0 / 0, v3.0.0 이전 탈퇴 회원의 숨김 관점 21개·숨김 댓글 7개
