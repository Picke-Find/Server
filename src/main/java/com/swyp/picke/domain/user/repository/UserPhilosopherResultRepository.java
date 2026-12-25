package com.swyp.picke.domain.user.repository;

import com.swyp.picke.domain.user.entity.UserPhilosopherResult;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserPhilosopherResultRepository extends JpaRepository<UserPhilosopherResult, Long> {

    Optional<UserPhilosopherResult> findByUserId(Long userId);
}
