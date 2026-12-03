package com.example.swp.features.ranking;

import com.example.swp.features.audit_log.AuditLogService;
import com.example.swp.features.criterion.Criterion;
import com.example.swp.features.hackathon_event.EventAccessGuard;
import com.example.swp.features.ranking.dto.TeamRankingResponse;
import com.example.swp.features.round.RoundRepository;
import com.example.swp.features.score.Score;
import com.example.swp.features.score.ScoreRepository;
import com.example.swp.features.submission.Submission;
import com.example.swp.features.submission.SubmissionRepository;
import com.example.swp.features.team.Team;
import com.example.swp.features.team.TeamRepository;
import com.example.swp.features.team.TeamStatus;
import com.example.swp.features.track.Track;
import com.example.swp.features.user.User;
import com.example.swp.features.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the ranking algorithm:
 * weighted score per judge -> average over judges -> rank per track -> tie-breakers -> manual override.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RankingServiceTest {

    private static final Long ROUND_ID = 1L;
    private static final LocalDateTime T0 = LocalDateTime.of(2026, 7, 1, 10, 0);

    @Mock private SubmissionRepository submissionRepository;
    @Mock private ScoreRepository scoreRepository;
    @Mock private RankOverrideRepository rankOverrideRepository;
    @Mock private RoundRepository roundRepository;
    @Mock private TeamRepository teamRepository;
    @Mock private UserRepository userRepository;
    @Mock private AuditLogService auditLogService;
    @Mock private EventAccessGuard eventAccessGuard;

    @InjectMocks private RankingService rankingService;

    private final Track trackA = track(1L, "AI");
    private final Track trackB = track(2L, "Web");
    // Two criteria with different weights (60% / 40%)
    private final Criterion innovation = criterion(1L, "Innovation", 60);
    private final Criterion feasibility = criterion(2L, "Feasibility", 40);
    private final User judge1 = user(101L);
    private final User judge2 = user(102L);

    private final List<Submission> submissions = new ArrayList<>();
    private final List<Score> scores = new ArrayList<>();

    @BeforeEach
    void setUp() {
        when(submissionRepository.findByRoundId(ROUND_ID)).thenReturn(submissions);
        // like the real query: only scores of the requested submissions
        when(scoreRepository.findBySubmissionIdIn(anyList())).thenAnswer(inv -> {
            List<Long> ids = inv.getArgument(0);
            return scores.stream().filter(sc -> ids.contains(sc.getSubmission().getId())).collect(Collectors.toList());
        });
        when(rankOverrideRepository.findByRoundId(ROUND_ID)).thenReturn(new ArrayList<>());
    }

    // ------------------------------------------------------------------ score formula

    @Test
    @DisplayName("Final score = average over judges of each judge's weighted score")
    void finalScoreIsAverageOfWeightedJudgeScores() {
        Submission s = submission(1L, team(1L, "Alpha", trackA), T0);
        // judge1: (8*60 + 6*40) / 100 = 7.2 ; judge2: (10*60 + 10*40) / 100 = 10 ; average = 8.6
        score(judge1, s, innovation, 8);
        score(judge1, s, feasibility, 6);
        score(judge2, s, innovation, 10);
        score(judge2, s, feasibility, 10);

        List<TeamRankingResponse> result = rankingService.getRankingForRound(ROUND_ID);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getFinalScore()).isEqualByComparingTo("8.60");
        assertThat(result.get(0).getRank()).isEqualTo(1);
    }

    @Test
    @DisplayName("Scores that are not finalized are ignored")
    void nonFinalizedScoresAreIgnored() {
        Submission s = submission(1L, team(1L, "Alpha", trackA), T0);
        score(judge1, s, innovation, 10);
        score(judge2, s, innovation, 0).setFinalized(false);

        List<TeamRankingResponse> result = rankingService.getRankingForRound(ROUND_ID);

        assertThat(result.get(0).getFinalScore()).isEqualByComparingTo("10.00");
    }

    @Test
    @DisplayName("A team without any finalized score is not ranked")
    void teamWithoutFinalizedScoreIsNotRanked() {
        Submission scored = submission(1L, team(1L, "Alpha", trackA), T0);
        Submission unscored = submission(2L, team(2L, "Beta", trackA), T0);
        score(judge1, scored, innovation, 5);
        score(judge1, unscored, innovation, 9).setFinalized(false);

        assertThat(names(rankingService.getRankingForRound(ROUND_ID))).containsExactly("Alpha");
    }

    @Test
    @DisplayName("Disqualified teams are removed from the ranking")
    void disqualifiedTeamsAreExcluded() {
        Team dq = team(2L, "Cheater", trackA);
        dq.setStatus(TeamStatus.DISQUALIFIED);
        scoreAll(submission(1L, team(1L, "Alpha", trackA), T0), 5);
        scoreAll(submission(2L, dq, T0), 10);

        assertThat(names(rankingService.getRankingForRound(ROUND_ID))).containsExactly("Alpha");
    }

    @Test
    @DisplayName("No submissions -> empty ranking")
    void emptyRoundGivesEmptyRanking() {
        assertThat(rankingService.getRankingForRound(ROUND_ID)).isEmpty();
    }

    @Test
    @DisplayName("calculateFinalScore of no scores is zero")
    void calculateFinalScoreOfEmptyListIsZero() {
        assertThat(rankingService.calculateFinalScore(List.of())).isEqualByComparingTo(BigDecimal.ZERO);
    }

    // ------------------------------------------------------------------ ranking per track

    @Test
    @DisplayName("Teams are ranked separately inside each track")
    void rankingIsPerTrack() {
        scoreAll(submission(1L, team(1L, "A-low", trackA), T0), 4);
        scoreAll(submission(2L, team(2L, "A-high", trackA), T0), 9);
        scoreAll(submission(3L, team(3L, "B-only", trackB), T0), 1);

        Map<String, TeamRankingResponse> byName = byName(rankingService.getRankingForRound(ROUND_ID));

        assertThat(byName.get("A-high").getRank()).isEqualTo(1);
        assertThat(byName.get("A-low").getRank()).isEqualTo(2);
        // lowest score overall, but alone in its track -> still rank 1
        assertThat(byName.get("B-only").getRank()).isEqualTo(1);
    }

    // ------------------------------------------------------------------ tie-breakers

    @Test
    @DisplayName("Tie-breaker 1: equal final score -> higher score on the heaviest criterion wins")
    void tieBreakOnHeaviestCriterion() {
        // Both: final score 6.8 ; "Strong" has 8 on Innovation (60%), "Weak" has 6
        Submission strong = submission(1L, team(1L, "Strong", trackA), T0.plusHours(5)); // submitted later
        Submission weak = submission(2L, team(2L, "Weak", trackA), T0);
        score(judge1, strong, innovation, 8);
        score(judge1, strong, feasibility, 5);
        score(judge1, weak, innovation, 6);
        score(judge1, weak, feasibility, 8);

        List<TeamRankingResponse> result = rankingService.getRankingForRound(ROUND_ID);

        assertThat(result.get(0).getFinalScore()).isEqualByComparingTo(result.get(1).getFinalScore());
        assertThat(names(result)).containsExactly("Strong", "Weak");
    }

    @Test
    @DisplayName("Tie-breaker 2: identical scores -> the team that submitted earlier wins")
    void tieBreakOnSubmissionTime() {
        scoreAll(submission(1L, team(1L, "Late", trackA), T0.plusMinutes(30)), 7);
        scoreAll(submission(2L, team(2L, "Early", trackA), T0), 7);

        assertThat(names(rankingService.getRankingForRound(ROUND_ID))).containsExactly("Early", "Late");
    }

    @Test
    @DisplayName("Tie-breaker 3: identical scores and time -> lower team id wins (deterministic)")
    void tieBreakOnTeamId() {
        scoreAll(submission(1L, team(20L, "Team20", trackA), T0), 7);
        scoreAll(submission(2L, team(10L, "Team10", trackA), T0), 7);

        assertThat(names(rankingService.getRankingForRound(ROUND_ID))).containsExactly("Team10", "Team20");
    }

    // ------------------------------------------------------------------ manual override

    @Test
    @DisplayName("Manual override moves a team up and swaps the displaced team into its old rank")
    void manualOverrideSwapsRanks() {
        Team t1 = team(1L, "T1", trackA);
        Team t2 = team(2L, "T2", trackA);
        Team t3 = team(3L, "T3", trackA);
        Team t4 = team(4L, "T4", trackA);
        scoreAll(submission(1L, t1, T0), 9);
        scoreAll(submission(2L, t2, T0), 8);
        scoreAll(submission(3L, t3, T0), 7);
        scoreAll(submission(4L, t4, T0), 6);

        RankOverride override = new RankOverride();
        override.setTeam(t4);
        override.setOverrideRank(3);
        override.setReason("Judge scoring error");
        when(rankOverrideRepository.findByRoundId(ROUND_ID)).thenReturn(List.of(override));

        List<TeamRankingResponse> result = rankingService.getRankingForRound(ROUND_ID);
        Map<String, TeamRankingResponse> byName = byName(result);

        assertThat(names(result)).containsExactly("T1", "T2", "T4", "T3");
        assertThat(byName.get("T4").getRank()).isEqualTo(3);
        assertThat(byName.get("T4").isManuallyAdjusted()).isTrue();
        assertThat(byName.get("T4").getOverrideReason()).isEqualTo("Judge scoring error");
        assertThat(byName.get("T3").getRank()).isEqualTo(4);
        assertThat(byName.get("T3").isManuallyAdjusted()).isFalse();
    }

    // ------------------------------------------------------------------ helpers

    /** Gives the same value on every criterion from judge1. */
    private void scoreAll(Submission s, int value) {
        score(judge1, s, innovation, value);
        score(judge1, s, feasibility, value);
    }

    private Score score(User judge, Submission s, Criterion c, int value) {
        Score score = new Score();
        score.setJudge(judge);
        score.setSubmission(s);
        score.setCriterion(c);
        score.setScoreValue(value);
        score.setFinalized(true);
        scores.add(score);
        return score;
    }

    private Submission submission(Long id, Team team, LocalDateTime submittedAt) {
        Submission s = new Submission();
        s.setId(id);
        s.setTeam(team);
        s.setSubmittedAt(submittedAt);
        submissions.add(s);
        return s;
    }

    private static Team team(Long id, String name, Track track) {
        Team t = new Team();
        t.setId(id);
        t.setName(name);
        t.setTrack(track);
        t.setStatus(TeamStatus.ACTIVE);
        return t;
    }

    private static Track track(Long id, String name) {
        Track t = new Track();
        t.setId(id);
        t.setName(name);
        return t;
    }

    private static Criterion criterion(Long id, String name, int weight) {
        Criterion c = new Criterion();
        c.setId(id);
        c.setName(name);
        c.setWeight(weight);
        c.setMaxScore(10);
        return c;
    }

    private static User user(Long id) {
        User u = new User();
        u.setId(id);
        return u;
    }

    private static List<String> names(List<TeamRankingResponse> rankings) {
        return rankings.stream().map(TeamRankingResponse::getTeamName).collect(Collectors.toList());
    }

    private static Map<String, TeamRankingResponse> byName(List<TeamRankingResponse> rankings) {
        return rankings.stream().collect(Collectors.toMap(TeamRankingResponse::getTeamName, r -> r));
    }
}
