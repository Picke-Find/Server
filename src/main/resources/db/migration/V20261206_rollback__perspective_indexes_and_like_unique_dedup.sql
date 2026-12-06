-- #773 되돌리기. 인덱스를 지우려면 엔티티 @Index 선언도 함께 되돌려야 한다 (남아 있으면 다음 배포 때 다시 생긴다).
DROP INDEX IF EXISTS idx_perspectives_battle;
DROP INDEX IF EXISTS idx_perspective_comments_perspective;

ALTER TABLE perspective_likes ADD CONSTRAINT perspective_likes_perspective_id_user_id_key UNIQUE (perspective_id, user_id);
ALTER TABLE comment_likes ADD CONSTRAINT comment_likes_comment_id_user_id_key UNIQUE (comment_id, user_id);
