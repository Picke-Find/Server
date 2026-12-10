package com.swyp.picke.domain.perspective.repository;

import com.swyp.picke.domain.classroom.entity.Classroom;
import com.swyp.picke.domain.perspective.entity.Perspective;
import com.swyp.picke.domain.perspective.enums.PerspectiveStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/**
 * perspectives.class_id: 일반 배틀 의견은 NULL, 클래스 내 의견은 클래스 id.
 * 배틀 단위 목록 조회는 Classroom 파라미터로 스코프를 명시한다 (null → class_id IS NULL).
 */
public interface PerspectiveRepository extends JpaRepository<Perspective, Long> {

    List<Perspective> findByBattleIdAndUserIdAndClassroomOrderByCreatedAtDesc(Long battleId, Long userId, Classroom classroom);

    // 클래스 참여 완료 판정(댓글 필수): 본인 최상위 의견 존재 여부
    boolean existsByBattleIdAndUserIdAndClassroomIdAndStatus(Long battleId, Long userId, Long classroomId, PerspectiveStatus status);

    // 클래스 결과·리포트용: 클래스 안의 PUBLISHED 의견 전체 / 본인 의견 (시간순)
    List<Perspective> findByClassroomIdAndStatusOrderByCreatedAtAsc(Long classroomId, PerspectiveStatus status);

    List<Perspective> findByClassroomIdAndUserIdAndStatusOrderByCreatedAtAsc(Long classroomId, Long userId, PerspectiveStatus status);

    @Query("select distinct p.user.id from Perspective p where p.classroom.id = :classroomId and p.status = :status")
    Set<Long> findUserIdsByClassroomIdAndStatus(@Param("classroomId") Long classroomId,
                                                @Param("status") PerspectiveStatus status);

    /** 탈퇴 시 클래스 의견만 숨긴다. 일반 배틀 의견은 작성자를 익명으로 보여 주며 남긴다 (#794) */
    @Modifying(flushAutomatically = true)
    @Query("update Perspective p set p.status = :hidden where p.user.id = :userId and p.classroom is not null and p.status <> :hidden")
    int hideClassPostsByUserId(@Param("userId") Long userId, @Param("hidden") PerspectiveStatus hidden);

    // 마이페이지: 일반 배틀 의견만
    List<Perspective> findByUserIdAndClassroomIsNullOrderByCreatedAtDesc(Long userId, Pageable pageable);

    long countByUserIdAndClassroomIsNull(Long userId);

    List<Perspective> findByBattleIdAndClassroomAndStatusOrderByCreatedAtDesc(Long battleId, Classroom classroom, PerspectiveStatus status, Pageable pageable);

    List<Perspective> findByBattleIdAndClassroomAndStatusAndCreatedAtBeforeOrderByCreatedAtDesc(Long battleId, Classroom classroom, PerspectiveStatus status, LocalDateTime cursor, Pageable pageable);

    List<Perspective> findByBattleIdAndClassroomAndOptionIdAndStatusOrderByCreatedAtDesc(Long battleId, Classroom classroom, Long optionId, PerspectiveStatus status, Pageable pageable);

    List<Perspective> findByBattleIdAndClassroomAndOptionIdAndStatusAndCreatedAtBeforeOrderByCreatedAtDesc(Long battleId, Classroom classroom, Long optionId, PerspectiveStatus status, LocalDateTime cursor, Pageable pageable);

    List<Perspective> findByBattleIdAndClassroomAndStatusOrderByLikeCountDescCreatedAtDesc(Long battleId, Classroom classroom, PerspectiveStatus status, Pageable pageable);

    List<Perspective> findByBattleIdAndClassroomAndOptionIdAndStatusOrderByLikeCountDescCreatedAtDesc(Long battleId, Classroom classroom, Long optionId, PerspectiveStatus status, Pageable pageable);

    // 베댓 보상 배치: 일반 배틀 의견만
    List<Perspective> findByBattleIdAndClassroomIsNullAndStatusOrderByLikeCountDescCreatedAtDesc(Long battleId, PerspectiveStatus status, Pageable pageable);

    // 운영자 인사이트: 클래스 공개 관점과 선택지를 한 번에 (먼저 쓴 순)
    @Query("select p from Perspective p join fetch p.option where p.classroom.id = :classId and p.status = :status order by p.createdAt asc, p.id asc")
    List<Perspective> findClassPostsWithOption(@Param("classId") Long classId, @Param("status") PerspectiveStatus status);

    // 주간 베스트 관점: 배틀 제목과 작성자가 고른 선택지를 함께 보여 준다
    @Query("select p from Perspective p join fetch p.battle join fetch p.option where p.id in :ids")
    List<Perspective> findAllWithBattleAndOptionByIdIn(@Param("ids") List<Long> ids);
}
