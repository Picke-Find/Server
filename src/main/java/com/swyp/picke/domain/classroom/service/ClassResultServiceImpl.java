package com.swyp.picke.domain.classroom.service;

import com.swyp.picke.domain.classroom.service.report.ClassReportViewRecorder;
import com.swyp.picke.global.infra.mixpanel.ClassFunnelTracker;
import com.swyp.picke.domain.battle.entity.BattleOption;
import com.swyp.picke.domain.classroom.dto.response.ClassInsightResponse;
import com.swyp.picke.domain.classroom.dto.response.ClassMyReportResponse;
import com.swyp.picke.domain.classroom.dto.response.ClassMyActivityResponse;
import com.swyp.picke.domain.classroom.dto.response.ClassResultResponse;
import com.swyp.picke.domain.classroom.entity.ClassDebateMessage;
import com.swyp.picke.domain.classroom.entity.ClassMember;
import com.swyp.picke.domain.classroom.entity.ClassReport;
import com.swyp.picke.domain.classroom.entity.Classroom;
import com.swyp.picke.domain.classroom.enums.ClassDebateSpeaker;
import com.swyp.picke.domain.classroom.enums.ClassMemberRole;
import com.swyp.picke.domain.classroom.enums.ClassReportStatus;
import com.swyp.picke.domain.classroom.enums.ClassReportType;
import com.swyp.picke.domain.classroom.enums.ClassReportViewState;
import com.swyp.picke.domain.classroom.repository.ClassDebateMessageRepository;
import com.swyp.picke.domain.classroom.repository.ClassReportRepository;
import com.swyp.picke.domain.classroom.service.ClassAccessService.ClassAccess;
import com.swyp.picke.domain.classroom.service.report.ClassReportSnapshotService;
import com.swyp.picke.domain.classroom.service.report.ClassResultStats;
import com.swyp.picke.domain.classroom.service.report.ClassResultStatsCalculator;
import com.swyp.picke.domain.classroom.service.report.MemberFeedbackInput;
import com.swyp.picke.domain.classroom.service.report.ReportContent;
import com.swyp.picke.domain.perspective.entity.Perspective;
import com.swyp.picke.domain.perspective.entity.PerspectiveComment;
import com.swyp.picke.domain.perspective.enums.PerspectiveStatus;
import com.swyp.picke.domain.perspective.repository.PerspectiveCommentRepository;
import com.swyp.picke.domain.perspective.repository.CommentLikeRepository;
import com.swyp.picke.domain.perspective.repository.PerspectiveLikeRepository;
import com.swyp.picke.domain.perspective.repository.PerspectiveRepository;
import com.swyp.picke.domain.vote.entity.BattleVote;
import com.swyp.picke.domain.vote.repository.BattleVoteRepository;
import com.swyp.picke.global.common.exception.CustomException;
import com.swyp.picke.global.common.exception.ErrorCode;
import com.swyp.picke.global.common.util.CursorParser;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.PageRequest;

/**
 * 결과 화면 조회. 저장된 리포트 content(JSON)를 응답으로 바꾸고, 근거 글은 현재 상태로 다시 읽어 삭제·숨김된 글은 뺀다.
 * 상태 판정 순서: 마감 전 → BEFORE_CLOSE, 스냅샷 없음(스케줄러 전) → PENDING, 리포트 행 없음 → NOT_ELIGIBLE, 그 외 리포트 status.
 */
@Service
@lombok.extern.slf4j.Slf4j
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ClassResultServiceImpl implements ClassResultService {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final ClassAccessService classAccessService;
    private final ClassReportRepository classReportRepository;
    private final ClassResultStatsCalculator statsCalculator;
    private final ClassMidVoteService classMidVoteService;
    private final ClassDebateMessageRepository debateMessageRepository;
    private final BattleVoteRepository battleVoteRepository;
    private final PerspectiveRepository perspectiveRepository;
    private final PerspectiveCommentRepository perspectiveCommentRepository;
    private final PerspectiveLikeRepository perspectiveLikeRepository;
    private final CommentLikeRepository commentLikeRepository;
    private final ClassReportViewRecorder reportViewRecorder;
    private final ClassFunnelTracker funnelTracker;
    private final ClassInsightAssembler insightAssembler;

    private static final int DEFAULT_ACTIVITY_PAGE_SIZE = 20;
    private static final int MAX_ACTIVITY_PAGE_SIZE = 100;

    @Override
    public ClassResultResponse getResult(Long userId, Long classId) {
        LocalDateTime now = LocalDateTime.now(KST);
        ClassAccess access = classAccessService.requireResultReadable(classId, userId, now);
        Classroom classroom = access.classroom();
        boolean closed = classroom.isClosed(now);
        ClassReport summary = findSummary(classId);

        ClassResultStats stats;
        String basis;
        LocalDateTime cutoffAt = null;
        if (summary != null && summary.getContent() != null && summary.getContent().get(ClassReportSnapshotService.KEY_STATS) != null) {
            stats = ClassResultStats.fromMap(ReportContent.map(summary.getContent(), ClassReportSnapshotService.KEY_STATS));
            basis = "SNAPSHOT";
            cutoffAt = parseTime(ReportContent.str(summary.getContent(), ClassReportSnapshotService.KEY_CUTOFF_AT));
        } else {
            stats = statsCalculator.calculate(classroom).stats();
            basis = "LIVE";
        }

        ClassReportViewState myState = access.member() == null ? null : myReportState(classroom, access.member(), summary, closed);
        ClassReportViewState insightState = access.role() == ClassMemberRole.OWNER ? insightState(summary, closed) : null;
        return new ClassResultResponse(
                classId, access.role(), classroom.getEffectiveCloseAt(), closed,
                classroom.getTicket().getReadGraceEndsAt(), basis, cutoffAt, toStats(stats), myState, insightState);
    }

    @Override
    public ClassMyReportResponse getMyReport(Long userId, Long classId) {
        LocalDateTime now = LocalDateTime.now(KST);
        ClassAccess access = classAccessService.requireResultReadable(classId, userId, now);
        ClassMember member = access.member();
        if (member == null) {
            throw new CustomException(ErrorCode.CLASS_MEMBER_ONLY); // 참여하지 않는 운영자는 개인 리포트가 없다
        }
        Classroom classroom = access.classroom();
        boolean closed = classroom.isClosed(now);
        ClassReport summary = findSummary(classId);
        ClassReport report = closed ? classReportRepository
                .findByClassroomIdAndMemberIdAndType(classId, member.getId(), ClassReportType.MEMBER_FEEDBACK).orElse(null) : null;
        ClassReportViewState state = myReportState(closed, summary, report);

        BattleVote vote = battleVoteRepository.findByBattleAndUserAndClassroom(classroom.getBattle(), member.getUser(), classroom).orElse(null);
        int perspectiveCount = perspectiveRepository
                .findByClassroomIdAndUserIdAndStatusOrderByCreatedAtAsc(classId, userId, PerspectiveStatus.PUBLISHED).size();
        int commentCount = perspectiveCommentRepository.findByClassroomIdAndUserIdAndHiddenFalseOrderByCreatedAtAsc(classId, userId).size();

        ClassMyReportResponse.Feedback feedback = null;
        LocalDateTime generatedAt = null;
        if (report != null && report.isDone()) {
            feedback = toFeedback(report.getContent(), userId);
            generatedAt = report.getGeneratedAt();
            recordReportView(classId, report, userId, "MEMBER", now);
        }
        return new ClassMyReportResponse(
                classId, state, report != null && isRetryable(report), classroom.getEffectiveCloseAt(),
                toOption(vote == null ? null : vote.getPreVoteOption()),
                classMidVoteService.choicesOf(classroom, vote),
                toOption(vote == null ? null : vote.getPostVoteOption()),
                perspectiveCount, commentCount, feedback, generatedAt);
    }

    @Override
    public ClassMyActivityResponse getMyActivity(Long userId, Long classId, String cursor, Integer size) {
        ClassAccess access = classAccessService.requireResultReadable(classId, userId, LocalDateTime.now(KST));
        if (access.member() == null) {
            throw new CustomException(ErrorCode.CLASS_MEMBER_ONLY);
        }

        int pageSize = size == null || size <= 0
                ? DEFAULT_ACTIVITY_PAGE_SIZE
                : Math.min(size, MAX_ACTIVITY_PAGE_SIZE);
        PageRequest pageable = PageRequest.of(0, pageSize);
        LocalDateTime before = CursorParser.parseDateTime(cursor);
        List<PerspectiveComment> comments = before == null
                ? perspectiveCommentRepository.findVisibleByClassroomIdAndUserIdOrderByCreatedAtDesc(classId, userId, pageable)
                : perspectiveCommentRepository.findVisibleByClassroomIdAndUserIdBeforeOrderByCreatedAtDesc(
                        classId, userId, before, pageable);

        List<ClassMyActivityResponse.Comment> items = comments.stream()
                .map(comment -> new ClassMyActivityResponse.Comment(
                        comment.getId(),
                        comment.getPerspective().getId(),
                        comment.getPerspective().getOption().getTitle(),
                        comment.getPerspective().getOption().getStance(),
                        comment.getContent(),
                        comment.getLikeCount(),
                        comment.getCreatedAt()))
                .toList();
        String nextCursor = comments.size() == pageSize
                ? comments.get(comments.size() - 1).getCreatedAt().toString()
                : null;
        long receivedLikeCount = perspectiveLikeRepository.countReceivedByUserInClass(classId, userId)
                + commentLikeRepository.countReceivedByUserInClass(classId, userId);
        long commentCount = perspectiveCommentRepository.countVisibleByClassroomIdAndUserId(classId, userId);
        return new ClassMyActivityResponse(classId, receivedLikeCount, commentCount, items,
                nextCursor, nextCursor != null);
    }

    @Override
    public ClassInsightResponse getInsight(Long userId, Long classId) {
        LocalDateTime now = LocalDateTime.now(KST);
        ClassAccess access = requireOwner(classId, userId, now);
        ClassReport summary = findSummary(classId);
        if (summary != null && summary.isDone()) {
            recordReportView(classId, summary, userId, "INSIGHT", now);
        }
        return toInsight(classId, summary, access.classroom().isClosed(now));
    }

    /** 완성된 리포트를 열었을 때만 열람으로 센다 (#689). 기록 실패는 조회를 막지 않는다 */
    private void recordReportView(Long classId, ClassReport report, Long userId, String reportType, LocalDateTime now) {
        boolean firstView = false;
        try {
            firstView = reportViewRecorder.record(classId, report.getId(), userId, now);
        } catch (Exception e) {
            log.warn("[ClassReport] view not recorded reportId={} : {}", report.getId(), e.getClass().getSimpleName());
        }
        java.util.Map<String, Object> props = new java.util.HashMap<>();
        props.put("report_type", reportType);
        props.put("report_state", report.getStatus().name());
        props.put("first_view", firstView);
        // 리포트가 준비된 뒤 열어 보기까지 걸린 시간 (#695)
        Long sinceReady = ClassFunnelTracker.secondsBetween(report.getGeneratedAt(), now);
        if (sinceReady != null) {
            props.put("seconds_since_ready", sinceReady);
        }
        funnelTracker.track(ClassFunnelTracker.CLASS_REPORT_VIEW, userId, classId, props);
    }

    @Override
    @Transactional
    public ClassInsightResponse retryInsight(Long userId, Long classId) {
        LocalDateTime now = LocalDateTime.now(KST);
        ClassAccess access = requireOwner(classId, userId, now);
        ClassReport summary = findSummary(classId);
        if (summary == null || !isRetryable(summary)) {
            throw new CustomException(ErrorCode.CLASS_REPORT_NOT_RETRYABLE);
        }
        summary.requeue(); // 스케줄러가 다음 틱에 같은 ai_job 으로 다시 시도한다
        return toInsight(classId, summary, access.classroom().isClosed(now));
    }

    @Override
    @Transactional
    public ClassMyReportResponse retryMyReport(Long userId, Long classId) {
        LocalDateTime now = LocalDateTime.now(KST);
        ClassAccess access = classAccessService.requireResultReadable(classId, userId, now);
        ClassMember member = access.member();
        if (member == null) {
            throw new CustomException(ErrorCode.CLASS_MEMBER_ONLY);
        }
        ClassReport report = access.classroom().isClosed(now) ? classReportRepository
                .findByClassroomIdAndMemberIdAndType(classId, member.getId(), ClassReportType.MEMBER_FEEDBACK).orElse(null) : null;
        if (report == null || !isRetryable(report)) {
            throw new CustomException(ErrorCode.CLASS_REPORT_NOT_RETRYABLE);
        }
        report.requeue(); // 스케줄러가 다음 틱에 같은 ai_job 으로 다시 시도한다
        return getMyReport(userId, classId);
    }

    // ===== 상태 판정 =====

    private ClassAccess requireOwner(Long classId, Long userId, LocalDateTime now) {
        ClassAccess access = classAccessService.requireResultReadable(classId, userId, now);
        if (access.role() != ClassMemberRole.OWNER) {
            throw new CustomException(ErrorCode.CLASS_OWNER_ONLY);
        }
        return access;
    }

    private ClassReport findSummary(Long classId) {
        return classReportRepository.findByClassroomIdAndTypeAndMemberIsNull(classId, ClassReportType.CLASS_SUMMARY).orElse(null);
    }

    private ClassReportViewState myReportState(Classroom classroom, ClassMember member, ClassReport summary, boolean closed) {
        ClassReport report = closed ? classReportRepository
                .findByClassroomIdAndMemberIdAndType(classroom.getId(), member.getId(), ClassReportType.MEMBER_FEEDBACK).orElse(null) : null;
        return myReportState(closed, summary, report);
    }

    private static ClassReportViewState myReportState(boolean closed, ClassReport summary, ClassReport report) {
        if (!closed) {
            return ClassReportViewState.BEFORE_CLOSE;
        }
        if (summary == null) {
            return ClassReportViewState.PENDING; // 마감은 됐지만 스냅샷이 아직 안 만들어짐
        }
        if (report == null) {
            return ClassReportViewState.NOT_ELIGIBLE;
        }
        return toViewState(report.getStatus());
    }

    private static ClassReportViewState insightState(ClassReport summary, boolean closed) {
        if (!closed) {
            return ClassReportViewState.BEFORE_CLOSE;
        }
        if (summary == null) {
            return ClassReportViewState.PENDING;
        }
        return toViewState(summary.getStatus());
    }

    private static ClassReportViewState toViewState(ClassReportStatus status) {
        return switch (status) {
            case PENDING -> ClassReportViewState.PENDING;
            case GENERATING -> ClassReportViewState.GENERATING;
            case SUCCEEDED -> ClassReportViewState.SUCCEEDED;
            case LIMITED -> ClassReportViewState.LIMITED;
            case FAILED -> ClassReportViewState.FAILED;
            case CANCELED -> ClassReportViewState.NOT_ELIGIBLE;
        };
    }

    private static boolean isRetryable(ClassReport report) {
        if (report.getStatus() != ClassReportStatus.FAILED) {
            return false;
        }
        return report.getAiJob() == null || report.getAiJob().getAttempt() < ClassReportSnapshotService.MAX_MANUAL_ATTEMPTS;
    }

    // ===== 응답 변환 =====

    private ClassInsightResponse toInsight(Long classId, ClassReport summary, boolean closed) {
        LocalDateTime cutoffAt = summary == null ? null
                : parseTime(ReportContent.str(summary.getContent(), ClassReportSnapshotService.KEY_CUTOFF_AT));
        return insightAssembler.assemble(classId, summary, insightState(summary, closed),
                summary != null && isRetryable(summary), cutoffAt);
    }

    /** 리포트 근거로 인용된 글을 종류별로 한 번씩 조회한 결과. */
    private record EvidenceSources(Map<Long, Perspective> perspectives,
                                   Map<Long, ClassDebateMessage> debateMessages,
                                   Map<Long, PerspectiveComment> comments) {
    }

    private EvidenceSources loadEvidenceSources(List<Map<String, Object>> refs) {
        Set<Long> perspectiveIds = new HashSet<>();
        Set<Long> debateIds = new HashSet<>();
        Set<Long> commentIds = new HashSet<>();
        for (Map<String, Object> ref : refs) {
            String sourceType = ReportContent.str(ref, "source_type");
            Long sourceId = ReportContent.asLong(ref.get("source_id"));
            if (sourceType == null || sourceId == null) {
                continue;
            }
            if (MemberFeedbackInput.SOURCE_PERSPECTIVE.equals(sourceType)) {
                perspectiveIds.add(sourceId);
            } else if (MemberFeedbackInput.SOURCE_DEBATE.equals(sourceType)) {
                debateIds.add(sourceId);
            } else {
                commentIds.add(sourceId);
            }
        }
        Map<Long, Perspective> perspectives = perspectiveIds.isEmpty() ? Map.of()
                : perspectiveRepository.findAllById(perspectiveIds).stream()
                        .collect(Collectors.toMap(Perspective::getId, Function.identity()));
        Map<Long, ClassDebateMessage> debateMessages = debateIds.isEmpty() ? Map.of()
                : debateMessageRepository.findAllWithMemberByIdIn(debateIds).stream()
                        .collect(Collectors.toMap(ClassDebateMessage::getId, Function.identity()));
        Map<Long, PerspectiveComment> comments = commentIds.isEmpty() ? Map.of()
                : perspectiveCommentRepository.findAllById(commentIds).stream()
                        .collect(Collectors.toMap(PerspectiveComment::getId, Function.identity()));
        return new EvidenceSources(perspectives, debateMessages, comments);
    }

    private ClassMyReportResponse.Feedback toFeedback(Map<String, Object> content, Long userId) {
        List<Map<String, Object>> refs = ReportContent.mapList(content, "evidence_refs");
        EvidenceSources sources = loadEvidenceSources(refs);
        List<ClassMyReportResponse.Evidence> evidence = new ArrayList<>();
        for (Map<String, Object> ref : refs) {
            String sourceType = ReportContent.str(ref, "source_type");
            Long sourceId = ReportContent.asLong(ref.get("source_id"));
            if (sourceType == null || sourceId == null) {
                continue;
            }
            String text = null;
            LocalDateTime createdAt = null;
            if (MemberFeedbackInput.SOURCE_PERSPECTIVE.equals(sourceType)) {
                Perspective p = sources.perspectives().get(sourceId);
                if (p == null || p.getStatus() != PerspectiveStatus.PUBLISHED || !Objects.equals(p.getUser().getId(), userId)) {
                    continue;
                }
                text = p.getContent();
                createdAt = p.getCreatedAt();
            } else if (MemberFeedbackInput.SOURCE_DEBATE.equals(sourceType)) {
                ClassDebateMessage m = sources.debateMessages().get(sourceId);
                if (m == null || m.getSpeaker() != ClassDebateSpeaker.USER
                        || !Objects.equals(m.getSession().getMember().getUser().getId(), userId)) {
                    continue;
                }
                text = m.getContent();
                createdAt = m.getCreatedAt();
            } else {
                PerspectiveComment c = sources.comments().get(sourceId);
                if (c == null || c.isHidden() || !Objects.equals(c.getUser().getId(), userId)) {
                    continue;
                }
                text = c.getContent();
                createdAt = c.getCreatedAt();
            }
            evidence.add(new ClassMyReportResponse.Evidence(ReportContent.str(ref, "field"), sourceType, sourceId,
                    ReportContent.str(ref, "quote"), text, createdAt));
        }
        return new ClassMyReportResponse.Feedback(
                ReportContent.str(content, "headline"),
                ReportContent.str(content, "judgment_basis"),
                toSection(ReportContent.map(content, "strength")),
                toSection(ReportContent.map(content, "next_focus")),
                ReportContent.str(content, "next_question"),
                evidence,
                ReportContent.str(content, "analysis_status"),
                ReportContent.str(content, "limited_reason"),
                ReportContent.str(content, "limited_message"),
                ReportContent.str(content, "limited_notice"),
                ReportContent.str(content, "coverage"),
                ReportContent.asInt(content, "excluded_count"));
    }

    private static ClassMyReportResponse.Section toSection(Map<String, Object> section) {
        if (section == null) {
            return null;
        }
        return new ClassMyReportResponse.Section(ReportContent.str(section, "title"), ReportContent.str(section, "body"));
    }

    private static ClassMyReportResponse.Option toOption(BattleOption option) {
        return option == null ? null : new ClassMyReportResponse.Option(option.getId(), option.getTitle(), option.getStance());
    }

    private static ClassResultResponse.Stats toStats(ClassResultStats stats) {
        List<ClassResultResponse.OptionStat> options = new ArrayList<>();
        for (ClassResultStats.OptionStat o : stats.options()) {
            options.add(new ClassResultResponse.OptionStat(o.optionId(), o.title(), o.stance(), o.preVoteCount(),
                    o.postVoteCount(), o.postVoteRatio()));
        }
        List<ClassResultResponse.CheckpointStat> checkpoints = new ArrayList<>();
        for (ClassResultStats.CheckpointStat c : stats.midVoteCheckpoints()) {
            List<ClassResultResponse.ChoiceStat> choices = new ArrayList<>();
            for (ClassResultStats.ChoiceStat choice : c.options()) {
                choices.add(new ClassResultResponse.ChoiceStat(choice.optionId(), choice.label(), choice.voteCount(), choice.ratio()));
            }
            checkpoints.add(new ClassResultResponse.CheckpointStat(c.checkpointId(), c.voteCount(), choices));
        }
        return new ClassResultResponse.Stats(stats.activeMemberCount(), stats.completedCount(), stats.participationRate(),
                stats.commentWriterCount(), stats.commentRate(), stats.postVoteCount(),
                stats.midVoteEnabled(), stats.midVoteCount(), options, checkpoints);
    }

    private static LocalDateTime parseTime(String value) {
        if (value == null) {
            return null;
        }
        try {
            return LocalDateTime.parse(value);
        } catch (Exception e) {
            return null;
        }
    }
}
