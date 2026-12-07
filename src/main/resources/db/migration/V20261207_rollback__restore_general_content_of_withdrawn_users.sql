-- #794 되돌리기. V20261207_03 으로 다시 보이게 한 관점 23개·댓글 9개를 다시 숨긴다.
-- 서버도 함께 되돌리지 않으면 이후 탈퇴 회원의 일반 배틀 글은 계속 남는다.
BEGIN;
UPDATE perspectives SET status = 'HIDDEN'
 WHERE id IN (4, 14, 26, 28, 31, 42, 56, 61, 87, 90, 91, 187, 189, 190, 193, 195, 199, 202, 205, 206, 209, 210, 215)
   AND status = 'PUBLISHED';
UPDATE perspective_comments SET hidden = true
 WHERE id IN (11, 13, 26, 30, 34, 35, 36, 39, 42)
   AND hidden = false;
COMMIT;
