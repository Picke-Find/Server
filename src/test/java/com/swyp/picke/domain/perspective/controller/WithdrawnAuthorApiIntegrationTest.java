package com.swyp.picke.domain.perspective.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.swyp.picke.domain.battle.entity.Battle;
import com.swyp.picke.domain.battle.entity.BattleOption;
import com.swyp.picke.domain.battle.enums.BattleCreatorType;
import com.swyp.picke.domain.battle.enums.BattleStatus;
import com.swyp.picke.domain.battle.repository.BattleOptionRepository;
import com.swyp.picke.domain.battle.repository.BattleRepository;
import com.swyp.picke.domain.classroom.service.UserClassWithdrawalService;
import com.swyp.picke.domain.oauth.jwt.JwtProvider;
import com.swyp.picke.domain.perspective.entity.Perspective;
import com.swyp.picke.domain.perspective.entity.PerspectiveComment;
import com.swyp.picke.domain.perspective.repository.PerspectiveCommentRepository;
import com.swyp.picke.domain.perspective.repository.PerspectiveRepository;
import com.swyp.picke.domain.user.enums.CharacterType;
import com.swyp.picke.domain.user.entity.User;
import com.swyp.picke.domain.user.entity.UserProfile;
import com.swyp.picke.domain.user.enums.UserRole;
import com.swyp.picke.domain.user.enums.UserStatus;
import com.swyp.picke.domain.user.repository.UserProfileRepository;
import com.swyp.picke.domain.user.repository.UserRepository;
import com.swyp.picke.domain.user.service.UserService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 탈퇴 회원의 일반 배틀 관점·댓글은 숨기지 않고 작성자만 익명으로 보여 준다 (#794).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WithdrawnAuthorApiIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JwtProvider jwtProvider;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private UserRepository userRepository;
    @Autowired private UserProfileRepository userProfileRepository;
    @Autowired private BattleRepository battleRepository;
    @Autowired private BattleOptionRepository battleOptionRepository;
    @Autowired private PerspectiveRepository perspectiveRepository;
    @Autowired private PerspectiveCommentRepository commentRepository;
    @Autowired private UserClassWithdrawalService userClassWithdrawalService;

    private final List<Long> userIds = new ArrayList<>();
    private final List<Long> profileIds = new ArrayList<>();
    private final List<Long> battleIds = new ArrayList<>();
    private final List<Long> optionIds = new ArrayList<>();
    private final List<Long> perspectiveIds = new ArrayList<>();
    private final List<Long> commentIds = new ArrayList<>();

    @AfterEach
    void tearDown() {
        commentRepository.deleteAllById(commentIds);
        perspectiveRepository.deleteAllById(perspectiveIds);
        battleOptionRepository.deleteAllById(optionIds);
        battleRepository.deleteAllById(battleIds);
        userProfileRepository.deleteAllById(profileIds);
        userRepository.deleteAllById(userIds);
    }

    @Test
    @DisplayName("탈퇴해도 일반 배틀 관점·댓글은 목록에 남고, 작성자는 임시 이름·빈 userTag 로 나온다")
    void withdrawnAuthorStaysVisibleAnonymized() throws Exception {
        User author = newUser("작성자닉");
        User viewer = newUser("보는사람");
        Battle battle = battle();
        Perspective perspective = perspective(battle, author);
        comment(perspective, author);

        transactionTemplate.executeWithoutResult(tx -> {
            User managed = userRepository.findById(author.getId()).orElseThrow();
            userClassWithdrawalService.apply(managed, LocalDateTime.now());
            managed.delete();
        });

        JsonNode perspectives = fetch("/api/v1/battles/" + battle.getId() + "/perspectives", viewer);
        JsonNode item = findById(perspectives.get("items"), "perspectiveId", perspective.getId());
        assertThat(item).as("탈퇴 회원의 일반 배틀 관점은 숨기지 않는다").isNotNull();
        assertThat(item.get("user").get("nickname").asText()).isEqualTo(UserService.WITHDRAWN_NICKNAME);
        assertThat(item.get("user").get("userTag").asText()).isEmpty();

        JsonNode comments = fetch("/api/v1/perspectives/" + perspective.getId() + "/comments", viewer);
        assertThat(comments.get("items")).hasSize(1);
        JsonNode commentUser = comments.get("items").get(0).get("user");
        assertThat(commentUser.get("nickname").asText()).isEqualTo(UserService.WITHDRAWN_NICKNAME);
        assertThat(commentUser.get("userTag").asText()).isEmpty();
        assertThat(comments.toString()).doesNotContain("작성자닉").doesNotContain(author.getUserTag());
    }

    private JsonNode fetch(String url, User viewer) throws Exception {
        String body = mockMvc.perform(get(url).header("Authorization",
                        "Bearer " + jwtProvider.createAccessToken(viewer.getId(), UserRole.USER.name())))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("data");
    }

    private static JsonNode findById(JsonNode items, String field, Long id) {
        for (JsonNode item : items) {
            if (item.get(field).asLong() == id) {
                return item;
            }
        }
        return null;
    }

    private User newUser(String nickname) {
        User user = userRepository.save(User.builder()
                .userTag("wd-" + UUID.randomUUID().toString().substring(0, 8))
                .nickname(nickname).role(UserRole.USER).status(UserStatus.ACTIVE).build());
        userIds.add(user.getId());
        profileIds.add(userProfileRepository.save(UserProfile.builder().user(user).nickname(nickname)
                .characterType(CharacterType.OWL).mannerTemperature(BigDecimal.valueOf(36.5)).build()).getId());
        return user;
    }

    private Battle battle() {
        Battle battle = battleRepository.save(Battle.builder()
                .title("탈퇴작성자-" + UUID.randomUUID().toString().substring(0, 8)).summary("요약").description("설명")
                .audioDuration(300).status(BattleStatus.PUBLISHED).creatorType(BattleCreatorType.ADMIN).build());
        battleIds.add(battle.getId());
        optionIds.add(battleOptionRepository.save(BattleOption.builder()
                .battle(battle).title("찬성").stance("근거").representative("칸트").displayOrder(1).build()).getId());
        return battle;
    }

    private Perspective perspective(Battle battle, User author) {
        BattleOption option = battleOptionRepository.findByBattle(battle).get(0);
        Perspective perspective = Perspective.builder().battle(battle).user(author).option(option).content("관점 본문").build();
        perspective.publish();
        Perspective saved = perspectiveRepository.save(perspective);
        perspectiveIds.add(saved.getId());
        return saved;
    }

    private void comment(Perspective perspective, User author) {
        PerspectiveComment comment = commentRepository.save(PerspectiveComment.builder()
                .perspective(perspective).user(author).content("댓글 본문").build());
        commentIds.add(comment.getId());
    }
}
