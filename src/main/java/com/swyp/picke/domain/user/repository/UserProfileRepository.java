package com.swyp.picke.domain.user.repository;

import com.swyp.picke.domain.user.entity.UserProfile;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface UserProfileRepository extends JpaRepository<UserProfile, Long> {

    Optional<UserProfile> findByUserId(Long userId);

    Optional<UserProfile> findByRecapShareKey(String recapShareKey);

    List<UserProfile> findAllByUserIdIn(Collection<Long> userIds);

    /** 철학자 유형 일괄 전환 대상: 탈퇴하지 않은 회원 */
    @Query("SELECT p.user.id FROM UserProfile p WHERE p.user.status <> com.swyp.picke.domain.user.enums.UserStatus.DELETED ORDER BY p.user.id")
    List<Long> findActiveUserIds();
}
