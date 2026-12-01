-- #739 배틀 참여자 수(battles.total_participants)를 실제 일반 투표 수로 다시 맞춘다.
-- 입장 크레딧을 낸 사전투표가 카운터에 반영되지 않던 버그로 값이 실제보다 적다 (운영: 카운터 합 93 / 실제 822).
-- 기준: 일반 투표(class_id IS NULL) 행 수. 봇·팀 계정·탈퇴 회원 투표도 포함한다 (코드가 원래 세던 방식과 같음).
-- 수정 코드 배포 뒤에 실행한다. 재실행해도 안전하다.

-- 1) 실행 전 확인: 값이 바뀌는 배틀
SELECT b.id, b.title, b.total_participants AS before, COALESCE(v.cnt, 0) AS after
FROM battles b
LEFT JOIN (
    SELECT battle_id, COUNT(*) AS cnt
    FROM votes
    WHERE class_id IS NULL
    GROUP BY battle_id
) v ON v.battle_id = b.id
WHERE COALESCE(b.total_participants, 0) <> COALESCE(v.cnt, 0)
ORDER BY after DESC;

-- 2) 보정
UPDATE battles b
SET total_participants = COALESCE(v.cnt, 0)
FROM battles b2
LEFT JOIN (
    SELECT battle_id, COUNT(*) AS cnt
    FROM votes
    WHERE class_id IS NULL
    GROUP BY battle_id
) v ON v.battle_id = b2.id
WHERE b.id = b2.id
  AND COALESCE(b.total_participants, 0) <> COALESCE(v.cnt, 0);
