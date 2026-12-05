package com.swyp.picke.domain.classroom.repository;

import com.swyp.picke.domain.classroom.entity.ClassDebateMessage;
import com.swyp.picke.domain.classroom.enums.ClassDebateSpeaker;
import java.util.List;
import java.util.Collection;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ClassDebateMessageRepository extends JpaRepository<ClassDebateMessage, Long> {

    List<ClassDebateMessage> findBySessionIdOrderByRoundIndexAscIdAsc(Long sessionId);

    Optional<ClassDebateMessage> findBySessionIdAndRoundIndexAndSpeaker(Long sessionId, int roundIndex, ClassDebateSpeaker speaker);

    /** 개인 리포트 근거 표시용: 메시지와 작성 멤버를 한 번에 가져온다 (작성자 확인에 세션·멤버가 필요). */
    @Query("select m from ClassDebateMessage m join fetch m.session s join fetch s.member where m.id in :ids")
    List<ClassDebateMessage> findAllWithMemberByIdIn(@Param("ids") Collection<Long> ids);
}
