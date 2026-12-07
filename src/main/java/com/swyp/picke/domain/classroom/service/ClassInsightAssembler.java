package com.swyp.picke.domain.classroom.service;

import com.swyp.picke.domain.battle.entity.BattleOption;
import com.swyp.picke.domain.classroom.dto.response.ClassInsightResponse;
import com.swyp.picke.domain.classroom.entity.ClassReport;
import com.swyp.picke.domain.classroom.enums.ClassReportViewState;
import com.swyp.picke.domain.classroom.service.report.ClassReportContentValidator;
import com.swyp.picke.domain.classroom.service.report.ClassReportSnapshotService;
import com.swyp.picke.domain.classroom.service.report.InsightPostRules;
import com.swyp.picke.domain.classroom.service.report.MemberFeedbackInput;
import com.swyp.picke.domain.classroom.service.report.ReportContent;
import com.swyp.picke.domain.classroom.service.report.ReportProfanityMasker;
import com.swyp.picke.domain.perspective.entity.Perspective;
import com.swyp.picke.domain.perspective.entity.PerspectiveComment;
import com.swyp.picke.domain.perspective.enums.PerspectiveStatus;
import com.swyp.picke.domain.perspective.repository.PerspectiveCommentRepository;
import com.swyp.picke.domain.perspective.repository.PerspectiveRepository;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 운영자 인사이트 응답 조립 (#771). 저장된 AI 인사이트의 근거·대표 의견을 지금 공개 상태인 글로 바꾸고,
 * 비어 있는 대표 의견·주요 의견(BEST·가장 논쟁)을 클래스 글로 채운다.
 * 클래스 공개 관점·댓글은 선택지와 함께 한 번만 읽어 모든 단계에서 같이 쓴다.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ClassInsightAssembler {

    static final String INSIGHT_FAILED_TEXT = "AI 요약을 준비하지 못했어요";
    static final int HIGHLIGHT_MAX = 2;

    private final PerspectiveRepository perspectiveRepository;
    private final PerspectiveCommentRepository perspectiveCommentRepository;

    /** 클래스 공개 글. 목록은 먼저 쓴 순서, 맵은 근거·대표 의견 ID 조회용 */
    private record ClassPosts(List<Perspective> perspectives,
                              List<PerspectiveComment> comments,
                              Map<Long, ClassInsightResponse.PublicPost> perspectiveById,
                              Map<Long, ClassInsightResponse.PublicPost> commentById) {
    }

    private ClassPosts loadPosts(Long classId) {
        List<Perspective> perspectives = perspectiveRepository.findClassPostsWithOption(classId, PerspectiveStatus.PUBLISHED);
        List<PerspectiveComment> comments = perspectiveCommentRepository.findVisibleClassPostsWithOption(classId);
        return new ClassPosts(perspectives, comments,
                perspectives.stream().collect(Collectors.toMap(Perspective::getId, ClassInsightAssembler::toPublic)),
                comments.stream().collect(Collectors.toMap(PerspectiveComment::getId, ClassInsightAssembler::toPublic)));
    }

    /**
     * 인사이트 응답을 만든다. 상태·재시도 가능 여부·마감 기준 시각은 호출한 쪽에서 정해 넘긴다.
     * 클래스 공개 글은 여기서 한 번만 읽어 근거·대표 의견·주요 의견·랜덤 채우기에 같이 쓴다.
     */
    public ClassInsightResponse assemble(Long classId, ClassReport summary, ClassReportViewState state,
                                         boolean retryable, LocalDateTime cutoffAt) {
        ClassPosts posts = loadPosts(classId);
        if (summary == null || !summary.isDone()) {
            String text = state == ClassReportViewState.FAILED ? INSIGHT_FAILED_TEXT : null;
            List<ClassInsightResponse.PublicPost> highlights = new ArrayList<>();
            backfillHighlights(highlights, posts);
            List<ClassInsightResponse.PublicPost> pool = randomPool(classId, posts);
            fillRandom(highlights, pool);
            KeyOpinions key = keyOpinions(posts, pool, highlights);
            return new ClassInsightResponse(classId, state, retryable, cutoffAt, null, text, null, 0, List.of(), highlights,
                    key.best(), key.mostDebated());
        }
        Map<String, Object> insight = ReportContent.map(summary.getContent(), ClassReportSnapshotService.KEY_INSIGHT);
        List<ClassInsightResponse.PublicPost> evidence = new ArrayList<>();
        for (String id : ReportContent.stringList(insight, "evidence_ids")) {
            ClassInsightResponse.PublicPost post = resolvePublic(id, posts);
            if (post != null) {
                evidence.add(post);
            }
        }
        List<ClassInsightResponse.PublicPost> highlights = new ArrayList<>();
        for (String id : ReportContent.stringList(insight, "highlight_ids")) {
            ClassInsightResponse.PublicPost post = resolvePublic(id, posts);
            // 대표 의견은 짧은 글을 빼고 서버 자동 선택과 같은 기준 (#721). 이미 저장된 리포트에도 적용된다
            if (post != null && highlights.size() < HIGHLIGHT_MAX && InsightPostRules.isAutoSelectable(post.content())) {
                highlights.add(post);
            }
        }
        backfillHighlights(highlights, posts);
        List<ClassInsightResponse.PublicPost> pool = randomPool(classId, posts);
        fillRandom(highlights, pool);
        KeyOpinions key = keyOpinions(posts, pool, highlights);
        return new ClassInsightResponse(
                classId, state, retryable, cutoffAt, summary.getGeneratedAt(),
                // 예전 문구로 저장된 LIMITED 인사이트도 현재 문구로 내려준다 (#661)
                state == ClassReportViewState.LIMITED ? ClassReportContentValidator.INSIGHT_LIMITED_TEXT
                        : ReportContent.str(insight, "insight_text"),
                ReportContent.str(insight, "coverage"),
                ReportContent.asInt(insight, "excluded_count"),
                evidence, highlights, key.best(), key.mostDebated());
    }

    private record KeyOpinions(String best, String mostDebated) {
    }

    /**
     * 주요 의견 (#673, #721). AI 와 상관없이 공개 의견·댓글의 좋아요·댓글 수로 고른다.
     * BEST = 좋아요 최다, 가장 논쟁이 활발했던 댓글 = BEST 를 뺀 나머지 중 달린 댓글 최다(댓글에는 답글이 없어 0). 같으면 먼저 쓴 글.
     * 비속어·짧은 글은 고르지 않는다(서버 자동 선택 기준). 고르는 순서:
     * 1) 대표 의견에 나오지 않은 글 → 2) 그런 글이 없으면 대표 의견과 같은 글(작은 반) →
     * 3) 기준에 맞는 글이 하나도 없는 반(ㅋㅋ·자판 누르기만)일 때만 랜덤 글 (#673 빈 칸 방지)
     */
    private static KeyOpinions keyOpinions(ClassPosts posts, List<ClassInsightResponse.PublicPost> pool,
                                    List<ClassInsightResponse.PublicPost> highlights) {
        List<KeyCandidate> candidates = new ArrayList<>();
        posts.perspectives().forEach(p -> candidates.add(new KeyCandidate(toPublic(p), p.getLikeCount(), p.getCommentCount())));
        posts.comments().forEach(c -> candidates.add(new KeyCandidate(toPublic(c), c.getLikeCount(), 0)));
        candidates.removeIf(c -> !InsightPostRules.isAutoSelectable(c.post().content()));
        // 먼저 쓴 글이 앞에 오도록 정렬한 뒤 stable sort 로 동점 처리
        candidates.sort(Comparator.comparing(c -> c.post().createdAt(), Comparator.nullsLast(Comparator.naturalOrder())));
        List<KeyCandidate> fresh = candidates.stream().filter(c -> !containsPost(highlights, c.post())).toList();
        List<KeyCandidate> shown = candidates.stream().filter(c -> containsPost(highlights, c.post())).toList();

        KeyCandidate best = pick(fresh, Comparator.comparingInt(KeyCandidate::likes), null);
        if (best == null) {
            best = pick(shown, Comparator.comparingInt(KeyCandidate::likes), null);
        }
        KeyCandidate debated = pick(fresh, Comparator.comparingInt(KeyCandidate::replies), best);
        if (debated == null) {
            debated = pick(shown, Comparator.comparingInt(KeyCandidate::replies), best);
        }
        String bestText = best == null ? null : best.post().content();
        String debatedText = debated == null ? null : debated.post().content();
        if (candidates.isEmpty()) {
            // 기준에 맞는 글이 없는 반은 랜덤 글로 채운다 (#673). 대표 의견과 겹치지 않는 글 먼저
            for (boolean allowHighlight : new boolean[]{false, true}) {
                for (ClassInsightResponse.PublicPost post : pool) {
                    if (bestText != null && debatedText != null) {
                        break;
                    }
                    if (post.content().equals(bestText) || post.content().equals(debatedText)
                            || (!allowHighlight && containsPost(highlights, post))) {
                        continue;
                    }
                    if (bestText == null) {
                        bestText = post.content();
                    } else {
                        debatedText = post.content();
                    }
                }
            }
        }
        return new KeyOpinions(bestText, debatedText);
    }

    private record KeyCandidate(ClassInsightResponse.PublicPost post, int likes, int replies) {
    }

    /** 점수가 가장 높은 후보. 후보는 먼저 쓴 순으로 정렬돼 있어 동점이면 먼저 쓴 글 */
    private static KeyCandidate pick(List<KeyCandidate> candidates, Comparator<KeyCandidate> score, KeyCandidate except) {
        return candidates.stream()
                .filter(c -> except == null || !Objects.equals(c.post(), except.post()))
                .sorted(score.reversed())
                .findFirst().orElse(null);
    }

    private static boolean containsPost(List<ClassInsightResponse.PublicPost> posts, ClassInsightResponse.PublicPost post) {
        return posts.stream().anyMatch(h -> Objects.equals(h.sourceType(), post.sourceType()) && Objects.equals(h.id(), post.id()));
    }

    /**
     * 비어 있는 대표 의견·주요 의견을 채울 랜덤 후보 (#673). 클래스의 공개 의견과 숨기지 않은 댓글 중 비속어가 없는 글.
     * 새로고침할 때마다 바뀌지 않도록 클래스 ID 로 섞는다.
     */
    private static List<ClassInsightResponse.PublicPost> randomPool(Long classId, ClassPosts posts) {
        List<ClassInsightResponse.PublicPost> pool = new ArrayList<>();
        posts.perspectives().forEach(p -> pool.add(toPublic(p)));
        posts.comments().forEach(c -> pool.add(toPublic(c)));
        pool.removeIf(post -> post.content() == null || post.content().isBlank()
                || ReportProfanityMasker.mask(post.content()).contains(ReportProfanityMasker.MASK));
        Collections.shuffle(pool, new Random(classId));
        return pool;
    }

    /** 대표 의견이 2건보다 적으면 랜덤 후보로 채운다 (#673) */
    private static void fillRandom(List<ClassInsightResponse.PublicPost> highlights, List<ClassInsightResponse.PublicPost> pool) {
        for (ClassInsightResponse.PublicPost post : pool) {
            if (highlights.size() >= HIGHLIGHT_MAX) {
                return;
            }
            boolean exists = highlights.stream().anyMatch(h ->
                    Objects.equals(h.sourceType(), post.sourceType()) && Objects.equals(h.id(), post.id()));
            if (!exists) {
                highlights.add(post);
            }
        }
    }

    /** 하이라이트가 2건 미만이면 최신 공개 의견으로 채운다 (AI 호출 없음). 비속어·이유 없는 글은 고르지 않는다 (#657) */
    private static void backfillHighlights(List<ClassInsightResponse.PublicPost> highlights, ClassPosts posts) {
        if (highlights.size() >= HIGHLIGHT_MAX) {
            return;
        }
        List<Perspective> recent = posts.perspectives();
        for (int i = recent.size() - 1; i >= 0 && highlights.size() < HIGHLIGHT_MAX; i--) {
            Perspective p = recent.get(i);
            if (!InsightPostRules.isAutoSelectable(p.getContent())) {
                continue;
            }
            boolean exists = highlights.stream().anyMatch(h ->
                    MemberFeedbackInput.SOURCE_PERSPECTIVE.equals(h.sourceType()) && Objects.equals(h.id(), p.getId()));
            if (!exists) {
                highlights.add(toPublic(p));
            }
        }
    }

    /** 리포트에 저장된 글 ID("p:12", "c:34")를 지금도 공개 상태인 이 클래스 글로 바꾼다. 삭제·숨김된 글은 null */
    private static ClassInsightResponse.PublicPost resolvePublic(String sourceId, ClassPosts posts) {
        if (sourceId == null || sourceId.length() < 3) {
            return null;
        }
        Long id = ReportContent.asLong(sourceId.substring(2));
        if (id == null) {
            return null;
        }
        return sourceId.startsWith("p:") ? posts.perspectiveById().get(id) : posts.commentById().get(id);
    }

    private static ClassInsightResponse.PublicPost toPublic(PerspectiveComment c) {
        BattleOption option = c.getPerspective() == null ? null : c.getPerspective().getOption();
        return new ClassInsightResponse.PublicPost(MemberFeedbackInput.SOURCE_COMMENT, c.getId(),
                option == null ? null : option.getId(), option == null ? null : option.getStance(), c.getContent(), c.getCreatedAt());
    }

    private static ClassInsightResponse.PublicPost toPublic(Perspective p) {
        BattleOption option = p.getOption();
        return new ClassInsightResponse.PublicPost(MemberFeedbackInput.SOURCE_PERSPECTIVE, p.getId(),
                option == null ? null : option.getId(), option == null ? null : option.getStance(), p.getContent(), p.getCreatedAt());
    }

}
