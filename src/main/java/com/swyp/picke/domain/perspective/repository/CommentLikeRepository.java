package com.swyp.picke.domain.perspective.repository;

import com.swyp.picke.domain.perspective.entity.CommentLike;
import com.swyp.picke.domain.perspective.entity.PerspectiveComment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface CommentLikeRepository extends JpaRepository<CommentLike, Long> {

    boolean existsByCommentAndUserId(PerspectiveComment comment, Long userId);

    // 목록 화면: 이 유저가 좋아요한 댓글 id 만 한 번에 가져온다
    @Query("select l.comment.id from CommentLike l where l.userId = :userId and l.comment.id in :commentIds")
    List<Long> findLikedCommentIds(@Param("userId") Long userId, @Param("commentIds") Collection<Long> commentIds);

    Optional<CommentLike> findByCommentAndUserId(PerspectiveComment comment, Long userId);

    void deleteAllByCommentIn(List<PerspectiveComment> comments);

    void deleteAllByComment(PerspectiveComment comment);

    @Query("""
            select count(l) from CommentLike l
            where l.comment.classroom.id = :classId
              and l.comment.user.id = :userId
              and l.comment.hidden = false
              and l.comment.perspective.status = com.swyp.picke.domain.perspective.enums.PerspectiveStatus.PUBLISHED
            """)
    long countReceivedByUserInClass(@Param("classId") Long classId, @Param("userId") Long userId);
}
