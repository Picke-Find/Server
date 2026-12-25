package com.swyp.picke.domain.user.service;

import com.swyp.picke.domain.battle.service.BattleQueryService;
import com.swyp.picke.domain.user.dto.request.UpdateUserProfileRequest;
import com.swyp.picke.domain.user.dto.response.MyProfileResponse;
import com.swyp.picke.domain.user.dto.response.UserSummary;
import com.swyp.picke.domain.user.enums.PhilosopherType;
import com.swyp.picke.domain.user.service.philosopher.PhilosopherFeature;
import com.swyp.picke.domain.user.enums.UserStatus;
import com.swyp.picke.domain.user.entity.User;
import com.swyp.picke.domain.user.entity.UserProfile;
import com.swyp.picke.domain.user.entity.UserSettings;
import com.swyp.picke.domain.user.entity.UserTendencyScore;
import com.swyp.picke.domain.user.repository.UserProfileRepository;
import com.swyp.picke.domain.user.repository.UserRepository;
import com.swyp.picke.domain.user.repository.UserSettingsRepository;
import com.swyp.picke.domain.user.repository.UserTendencyScoreRepository;
import com.swyp.picke.domain.vote.service.VoteQueryService;
import com.swyp.picke.global.common.exception.CustomException;
import com.swyp.picke.global.common.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {

    private static final int PHILOSOPHER_CALC_THRESHOLD = 5;

    private final UserRepository userRepository;
    private final UserProfileRepository userProfileRepository;
    private final UserSettingsRepository userSettingsRepository;
    private final UserTendencyScoreRepository userTendencyScoreRepository;
    private final VoteQueryService voteQueryService;
    private final BattleQueryService battleQueryService;
    private final PhilosopherFeature philosopherFeature;

    @Transactional
    public MyProfileResponse updateMyProfile(UpdateUserProfileRequest request) {
        User user = findCurrentUser();
        UserProfile profile = findUserProfile(user.getId());
        profile.update(request.nickname(), request.characterType());
        return new MyProfileResponse(
                user.getUserTag(),
                profile.getNickname(),
                profile.getCharacterType(),
                profile.getUpdatedAt()
        );
    }

    @Transactional(readOnly = true)
    public User findByUserTag(String userTag) {
        if (userTag == null || userTag.isBlank()) {
            throw new CustomException(ErrorCode.USER_NOT_FOUND);
        }

        return userRepository.findByUserTag(userTag)
                .orElseThrow(() -> new CustomException(ErrorCode.USER_NOT_FOUND));
    }

    /** 추천용 철학자 유형. 유동화가 켜져 있으면 저장된 유형만 쓰고, 유효 5개 미만이면 null (소크라테스로 보지 않는다) */
    @Transactional
    public PhilosopherType getPhilosopherType(Long userId) {
        UserProfile profile = findUserProfile(userId);

        if (philosopherFeature.isDynamicEnabled() || profile.getPhilosopherType() != null) {
            return profile.getPhilosopherType();
        }

        long totalVotes = voteQueryService.countTotalParticipation(userId);
        if (totalVotes < PHILOSOPHER_CALC_THRESHOLD) {
            return PhilosopherType.SOCRATES;
        }

        List<Long> optionIds = voteQueryService.findFirstNVotedOptionIds(userId, PHILOSOPHER_CALC_THRESHOLD);
        return battleQueryService.getTopPhilosopherTagNameFromOptions(optionIds)
                .map(PhilosopherType::fromLabel)
                .map(type -> {
                    profile.updatePhilosopherType(type);
                    return type;
                })
                .orElse(PhilosopherType.SOCRATES);
    }


    /**
     * 탈퇴 회원이 작성자로 나올 때 보여 줄 이름 (#794, 기획 확정).
     * 일반 배틀 관점·댓글은 탈퇴 후에도 남기고, 작성자는 닉네임·userTag 를 감춰 이 이름으로 보여 준다.
     */
    public static final String WITHDRAWN_NICKNAME = "떠난 사유자";

    public UserSummary findSummaryById(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new CustomException(ErrorCode.USER_NOT_FOUND));
        return toSummary(user, findUserProfile(user.getId()));
    }

    /** 탈퇴 회원은 닉네임·userTag 를 감춘다. 캐릭터는 가입 때 무작위로 받은 것이라 그대로 둔다 (앱 이미지 표시 유지) */
    private static UserSummary toSummary(User user, UserProfile profile) {
        String characterType = profile.getCharacterType() != null ? profile.getCharacterType().name() : null;
        if (user.getStatus() == UserStatus.DELETED) {
            return new UserSummary("", WITHDRAWN_NICKNAME, characterType);
        }
        return new UserSummary(user.getUserTag(), profile.getNickname(), characterType);
    }

    /**
     * 목록 화면용 작성자 요약을 한 번에 조회한다 (users 1번 + user_profiles 1번).
     * findSummaryById 와 같게, 유저나 프로필이 없는 id 가 섞여 있으면 USER_NOT_FOUND 를 던진다.
     */
    public Map<Long, UserSummary> findSummariesByIds(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = userIds.stream().distinct().toList();
        Map<Long, User> users = userRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        Map<Long, UserProfile> profiles = userProfileRepository.findAllByUserIdIn(ids).stream()
                .collect(Collectors.toMap(profile -> profile.getUser().getId(), Function.identity(), (a, b) -> a));

        Map<Long, UserSummary> summaries = new HashMap<>();
        for (Long id : ids) {
            User user = users.get(id);
            UserProfile profile = profiles.get(id);
            if (user == null || profile == null) {
                throw new CustomException(ErrorCode.USER_NOT_FOUND);
            }
            summaries.put(id, toSummary(user, profile));
        }
        return summaries;
    }

    public User findCurrentUser() {
        // 1. SecurityContext에서 현재 로그인한 유저의 인증 정보(토큰 정보)를 가져옵니다.
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        // 2. 인증 정보가 없거나 비로그인 상태면 에러를 던집니다.
        if (authentication == null || !authentication.isAuthenticated() || "anonymousUser".equals(authentication.getPrincipal())) {
            throw new CustomException(ErrorCode.USER_NOT_FOUND); // 또는 권한 없음(UNAUTHORIZED) 에러 코드로 변경하셔도 좋습니다.
        }

        // 3. Principal 객체에서 userId를 추출합니다. (컨트롤러에서 @AuthenticationPrincipal Long userId 로 받던 것과 같은 원리)
        Long userId = Long.valueOf(authentication.getPrincipal().toString());

        // 4. 진짜 '내' ID로 DB에서 유저를 조회해서 반환합니다!
        return userRepository.findById(userId)
                .orElseThrow(() -> new CustomException(ErrorCode.USER_NOT_FOUND));
    }

    public UserProfile findUserProfile(Long userId) {
        return userProfileRepository.findByUserId(userId)
                .orElseThrow(() -> new CustomException(ErrorCode.USER_NOT_FOUND));
    }

    public UserSettings findUserSettings(Long userId) {
        return userSettingsRepository.findByUserId(userId)
                .orElseThrow(() -> new CustomException(ErrorCode.USER_NOT_FOUND));
    }

    public UserTendencyScore findUserTendencyScore(Long userId) {
        return userTendencyScoreRepository.findByUserId(userId)
                .orElseThrow(() -> new CustomException(ErrorCode.USER_NOT_FOUND));
    }
}