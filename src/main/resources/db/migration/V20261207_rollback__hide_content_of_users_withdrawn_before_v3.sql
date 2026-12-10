-- #792 되돌리기. V20261207_02 로 숨긴 관점 21개·댓글 7개만 원래 상태(관점 PUBLISHED, 댓글 보임)로 돌린다.
-- id 는 실행 직후 운영 DB 에서 확인한 값이다 (v3.0.0 이전 탈퇴 회원의 숨김 글과 정확히 일치).
-- 그 뒤 관리자가 따로 숨긴 글이 섞이지 않도록 조건 대신 id 목록을 쓴다.

BEGIN;
UPDATE perspectives SET status = 'PUBLISHED'
 WHERE id IN (4, 14, 26, 28, 31, 42, 56, 61, 87, 90, 91, 187, 190, 193, 199, 202, 205, 206, 209, 210, 215)
   AND status = 'HIDDEN';
UPDATE perspective_comments SET hidden = false
 WHERE id IN (11, 13, 26, 30, 35, 36, 39)
   AND hidden = true;
COMMIT;
