package com.swyp.picke.domain.user.entity;

import com.swyp.picke.domain.user.enums.UserRole;
import com.swyp.picke.domain.user.enums.UserStatus;
import com.swyp.picke.global.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Getter
@Entity
@Table(name = "users")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User extends BaseEntity {

    @Column(name = "user_tag", nullable = false, unique = true, length = 30)
    private String userTag;

    @Column(length = 50)
    private String nickname;

    @Column(name = "character_url", columnDefinition = "TEXT")
    private String characterUrl;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserRole role;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserStatus status;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    @Column(nullable = false, columnDefinition = "INT DEFAULT 0")
    private int credit = 0;

    @Builder
    private User(String userTag, String nickname, String characterUrl, UserRole role, UserStatus status) {
        this.userTag = userTag;
        this.nickname = nickname;
        this.characterUrl = characterUrl;
        this.role = role;
        this.status = status;
        this.credit = 0;
    }

    public void delete() {
        this.status = UserStatus.DELETED;
        this.deletedAt = LocalDateTime.now();
    }

    /** 탈퇴로 바꾼 회원 태그의 접두어. 뒤에 회원 ID 를 붙여 유일성을 지킨다 (user_tag 30자 이내) */
    public static final String WITHDRAWN_TAG_PREFIX = "deleted_";

    /**
     * 회원 탈퇴. 상태를 바꾸고 다른 사람이 알아볼 수 있는 닉네임·회원 태그를 지운다 (#796, 이용약관 9조·처리방침 10조).
     * 남겨 두는 글은 이 행에 연결되므로 닉네임은 탈퇴 표시 이름으로 바꾼다.
     */
    public void withdraw(String withdrawnNickname) {
        delete();
        this.nickname = withdrawnNickname;
        this.userTag = WITHDRAWN_TAG_PREFIX + getId();
    }

    /**
     * 테스트나 메모리 상 도메인 계산에서만 사용하는 보조 메서드.
     * 실제 영속 잔액 반영은 CreditService 가 원자 UPDATE 쿼리로 처리한다.
     */
    public void addCredit(int amount) {
        this.credit += amount;
    }
}
