package com.swyp.picke.domain.user.repository;

import com.swyp.picke.domain.user.entity.PhilosopherTypeHistory;
import com.swyp.picke.domain.user.enums.PhilosopherTypeTrigger;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PhilosopherTypeHistoryRepository extends JpaRepository<PhilosopherTypeHistory, Long> {

    /** 아직 알림을 만들지 않은 A → B 변경 이력 (탈퇴 회원 제외) */
    @Query("SELECT h FROM PhilosopherTypeHistory h JOIN FETCH h.user u " +
            "WHERE h.trigger = :trigger AND h.notifiedAt IS NULL " +
            "AND h.beforeType IS NOT NULL AND h.afterType IS NOT NULL AND h.beforeType <> h.afterType " +
            "AND u.status <> com.swyp.picke.domain.user.enums.UserStatus.DELETED " +
            "ORDER BY h.id")
    List<PhilosopherTypeHistory> findPendingNotifications(@Param("trigger") PhilosopherTypeTrigger trigger);

    List<PhilosopherTypeHistory> findByUserIdOrderByIdDesc(Long userId);
}
