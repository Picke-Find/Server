package com.swyp.picke.domain.classroom.service;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.swyp.picke.domain.classroom.enums.ClassMemberStatus;
import com.swyp.picke.domain.classroom.enums.ClassStatus;
import com.swyp.picke.domain.classroom.repository.ClassMemberRepository;
import com.swyp.picke.domain.classroom.repository.ClassroomRepository;
import com.swyp.picke.domain.perspective.enums.PerspectiveStatus;
import com.swyp.picke.domain.perspective.repository.PerspectiveCommentRepository;
import com.swyp.picke.domain.perspective.repository.PerspectiveRepository;
import com.swyp.picke.domain.user.entity.User;
import com.swyp.picke.domain.user.enums.UserRole;
import com.swyp.picke.domain.user.enums.UserStatus;
import com.swyp.picke.domain.user.repository.UserBattleRepository;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class UserClassWithdrawalServiceTest {

    @Mock private ClassroomRepository classroomRepository;
    @Mock private ClassMemberRepository classMemberRepository;
    @Mock private UserBattleRepository userBattleRepository;
    @Mock private PerspectiveRepository perspectiveRepository;
    @Mock private PerspectiveCommentRepository perspectiveCommentRepository;

    @InjectMocks
    private UserClassWithdrawalService service;

    @Test
    @DisplayName("탈퇴 시 클래스 의견·댓글만 숨기고 일반 배틀 의견·댓글은 남긴다 (#794)")
    void apply_hidesOnlyClassContent() {
        User user = User.builder().userTag("t").nickname("n").role(UserRole.USER).status(UserStatus.ACTIVE).build();
        ReflectionTestUtils.setField(user, "id", 7L);
        when(classroomRepository.findByOwnerIdAndStatus(7L, ClassStatus.ACTIVE)).thenReturn(List.of());
        when(classMemberRepository.findByUserIdAndStatus(7L, ClassMemberStatus.ACTIVE)).thenReturn(List.of());

        service.apply(user, LocalDateTime.of(2026, 12, 7, 12, 0));

        verify(perspectiveRepository).hideClassPostsByUserId(7L, PerspectiveStatus.HIDDEN);
        verify(perspectiveCommentRepository).hideClassCommentsByUserId(7L);
        verify(userBattleRepository, never()).findClassroomIdsWithActivity(anyLong(), org.mockito.ArgumentMatchers.anySet());
    }
}
