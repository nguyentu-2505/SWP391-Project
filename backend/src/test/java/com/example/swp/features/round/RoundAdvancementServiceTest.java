package com.example.swp.features.round;

import com.example.swp.features.audit_log.AuditLogService;
import com.example.swp.features.hackathon_event.EventAccessGuard;
import com.example.swp.features.hackathon_event.EventCompletionService;
import com.example.swp.features.hackathon_event.HackathonEvent;
import com.example.swp.features.hackathon_event.HackathonStatus;
import com.example.swp.features.notification.NotificationService;
import com.example.swp.features.ranking.RankingService;
import com.example.swp.features.ranking.dto.TeamRankingResponse;
import com.example.swp.features.score.ScoreService;
import com.example.swp.features.team.Team;
import com.example.swp.features.team.TeamRepository;
import com.example.swp.features.team.TeamStatus;
import com.example.swp.features.team_member.TeamMember;
import com.example.swp.features.track.Track;
import com.example.swp.features.user.Role;
import com.example.swp.features.user.User;
import com.example.swp.features.user.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Unit tests for moving teams from one round to the next (manual and scheduled).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RoundAdvancementServiceTest {

    @Mock private RoundRepository roundRepository;
    @Mock private TeamRepository teamRepository;
    @Mock private TeamRoundAdvancementRepository advancementRepository;
    @Mock private RankingService rankingService;
    @Mock private ScoreService scoreService;
    @Mock private AuditLogService auditLogService;
    @Mock private UserRepository userRepository;
    @Mock private EventCompletionService eventCompletionService;
    @Mock private EventAccessGuard eventAccessGuard;
    @Mock private NotificationService notificationService;

    @InjectMocks private RoundAdvancementService service;

    private final User organizer = user(1L, "organizer1", Role.ORGANIZER);
    private final User admin = user(2L, "admin", Role.ADMIN);
    private HackathonEvent event;
    private Round round1;
    private Round round2;
    private final Track trackA = track(1L, "AI");
    private final Track trackB = track(2L, "Web");

    @BeforeEach
    void setUp() {
        event = new HackathonEvent();
        event.setId(10L);
        event.setName("Hackathon");
        event.setStatus(HackathonStatus.IN_PROGRESS);
        event.setOrganizer(organizer);

        round1 = round(100L, 1, 1);
        round2 = round(200L, 2, 1);
        when(roundRepository.findById(100L)).thenReturn(Optional.of(round1));
        when(roundRepository.findByHackathonEventIdAndRoundOrder(10L, 2)).thenReturn(List.of(round2));
        when(roundRepository.findByHackathonEventIdAndRoundOrder(10L, 3)).thenReturn(List.of());
        when(userRepository.findByUsername("organizer1")).thenReturn(Optional.of(organizer));
        when(userRepository.findByRole(Role.ADMIN)).thenReturn(List.of(admin));
        when(eventCompletionService.completeEvent(any())).thenAnswer(inv -> inv.getArgument(0));

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("organizer1", null, List.of()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    // ------------------------------------------------------------------ manual advance

    @Test
    @DisplayName("Manual advance is rejected while the round is still running")
    void cannotAdvanceBeforeRoundEnds() {
        round1.setEndTime(LocalDateTime.now().plusHours(2));

        assertThatThrownBy(() -> service.advanceTeams(100L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("before the round has ended");
        verify(advancementRepository, never()).saveAll(anyList());
    }

    @Test
    @DisplayName("Manual advance is rejected when the round was already advanced")
    void cannotAdvanceTwice() {
        when(advancementRepository.existsByFromRoundId(100L)).thenReturn(true);

        assertThatThrownBy(() -> service.advanceTeams(100L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("already been advanced");
    }

    @Test
    @DisplayName("Manual advance checks that the caller may manage the event")
    void manualAdvanceChecksOwnership() {
        doThrow(new org.springframework.security.access.AccessDeniedException("nope"))
                .when(eventAccessGuard).requireCanManage(event);

        assertThatThrownBy(() -> service.advanceTeams(100L))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        verify(advancementRepository, never()).saveAll(anyList());
    }

    @Test
    @DisplayName("Top N of EACH track advance; the others are eliminated (disqualified)")
    void topNPerTrackAdvanceOthersEliminated() {
        Team a1 = team(1L, "A1", trackA);
        Team a2 = team(2L, "A2", trackA);
        Team b1 = team(3L, "B1", trackB);
        Team b2 = team(4L, "B2", trackB);
        // rankings are sorted by track then rank (as RankingService returns them)
        givenRanking(a1, a2, b1, b2);

        String message = service.advanceTeams(100L);

        assertThat(message).contains("advanced successfully");
        assertThat(advancedTeamNames()).containsExactlyInAnyOrder("A1", "B1");
        assertThat(a2.getStatus()).isEqualTo(TeamStatus.DISQUALIFIED);
        assertThat(b2.getStatus()).isEqualTo(TeamStatus.DISQUALIFIED);
        assertThat(a2.getDisqualificationReason()).contains("Eliminated after Round 1");
        assertThat(a2.getDisqualifiedBy()).isSameAs(organizer);
        assertThat(a1.getStatus()).isEqualTo(TeamStatus.ACTIVE);
    }

    @Test
    @DisplayName("Advancement slots are respected (2 slots -> 2 teams per track)")
    void advancementSlotsAreRespected() {
        round1.setAdvancementSlots(2);
        Team a1 = team(1L, "A1", trackA);
        Team a2 = team(2L, "A2", trackA);
        Team a3 = team(3L, "A3", trackA);
        givenRanking(a1, a2, a3);

        service.advanceTeams(100L);

        assertThat(advancedTeamNames()).containsExactly("A1", "A2");
        assertThat(a3.getStatus()).isEqualTo(TeamStatus.DISQUALIFIED);
    }

    @Test
    @DisplayName("Advanced and eliminated team members are notified")
    void teamMembersAreNotified() {
        Team a1 = team(1L, "A1", trackA);
        Team a2 = team(2L, "A2", trackA);
        addMember(a1, user(50L, "student1", Role.PARTICIPANT));
        addMember(a2, user(51L, "student2", Role.PARTICIPANT));
        givenRanking(a1, a2);

        service.advanceTeams(100L);

        verify(notificationService).createNotifications(anyList(), eq("Round Advanced!"), any(), any(), any(), eq(1L));
        verify(notificationService).createNotifications(anyList(), eq("Team Eliminated"), any(), any(), any(), eq(2L));
    }

    @Test
    @DisplayName("Advancing the last round completes the event instead")
    void lastRoundCompletesEvent() {
        when(roundRepository.findByHackathonEventIdAndRoundOrder(10L, 2)).thenReturn(List.of());

        String message = service.advanceTeams(100L);

        assertThat(message).contains("Hackathon event marked as COMPLETED");
        verify(eventCompletionService).completeEvent(event);
        verify(advancementRepository, never()).saveAll(anyList());
    }

    @Test
    @DisplayName("No ranked teams -> advance is rejected")
    void emptyRankingIsRejected() {
        when(rankingService.getRankingForRound(100L)).thenReturn(List.of());

        assertThatThrownBy(() -> service.advanceTeams(100L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Rankings are empty");
    }

    // ------------------------------------------------------------------ scheduled (automatic) advance

    @Test
    @DisplayName("Scheduler: finalizes scores, advances teams and closes the round")
    void autoAdvanceFinalizesAdvancesAndCloses() {
        SecurityContextHolder.clearContext(); // the scheduler has no logged-in user
        Team a1 = team(1L, "A1", trackA);
        Team a2 = team(2L, "A2", trackA);
        givenRanking(a1, a2);

        service.autoAdvanceRound(100L);

        verify(scoreService).finalizeScores(100L);
        assertThat(advancedTeamNames()).containsExactly("A1");
        // the system actor (first admin) is recorded as the one who eliminated the team
        assertThat(a2.getDisqualifiedBy()).isSameAs(admin);
        assertThat(round1.getGradingEnded()).isTrue();
        verify(roundRepository).save(round1);
    }

    @Test
    @DisplayName("Scheduler: a round already advanced manually is only closed, not advanced again")
    void autoAdvanceSkipsManuallyAdvancedRound() {
        when(advancementRepository.existsByFromRoundId(100L)).thenReturn(true);

        service.autoAdvanceRound(100L);

        verify(scoreService, never()).finalizeScores(anyLong());
        verify(advancementRepository, never()).saveAll(anyList());
        assertThat(round1.getGradingEnded()).isTrue();
    }

    @Test
    @DisplayName("Scheduler: rounds of a cancelled event are only closed")
    void autoAdvanceSkipsCancelledEvent() {
        event.setStatus(HackathonStatus.CANCELLED);

        service.autoAdvanceRound(100L);

        verify(scoreService, never()).finalizeScores(anyLong());
        verify(eventCompletionService, never()).completeEvent(any());
        assertThat(round1.getGradingEnded()).isTrue();
    }

    @Test
    @DisplayName("Scheduler: nothing to advance still closes the round (no endless retry)")
    void autoAdvanceWithNoRankingStillClosesRound() {
        when(rankingService.getRankingForRound(100L)).thenReturn(List.of());

        service.autoAdvanceRound(100L);

        assertThat(round1.getGradingEnded()).isTrue();
        verify(roundRepository).save(round1);
    }

    // ------------------------------------------------------------------ helpers

    private void givenRanking(Team... teams) {
        List<TeamRankingResponse> ranking = new ArrayList<>();
        int rank = 0;
        Long lastTrack = null;
        for (Team t : teams) {
            Long trackId = t.getTrack().getId();
            rank = trackId.equals(lastTrack) ? rank + 1 : 1;
            lastTrack = trackId;
            TeamRankingResponse r = new TeamRankingResponse();
            r.setTeamId(t.getId());
            r.setTeamName(t.getName());
            r.setTrackId(trackId);
            r.setRank(rank);
            ranking.add(r);
        }
        when(rankingService.getRankingForRound(100L)).thenReturn(ranking);
        when(teamRepository.findAllById(anyList())).thenReturn(List.of(teams));
    }

    @SuppressWarnings("unchecked")
    private List<String> advancedTeamNames() {
        ArgumentCaptor<List<TeamRoundAdvancement>> captor = ArgumentCaptor.forClass(List.class);
        verify(advancementRepository).saveAll(captor.capture());
        captor.getValue().forEach(adv -> {
            assertThat(adv.getFromRound()).isSameAs(round1);
            assertThat(adv.getToRound()).isSameAs(round2);
        });
        return captor.getValue().stream().map(a -> a.getTeam().getName()).collect(Collectors.toList());
    }

    private Round round(Long id, int order, int slots) {
        Round r = new Round();
        r.setId(id);
        r.setName("Round " + order);
        r.setRoundOrder(order);
        r.setAdvancementSlots(slots);
        r.setHackathonEvent(event);
        r.setEndTime(LocalDateTime.now().minusHours(1)); // already ended
        r.setGradingEnded(false);
        return r;
    }

    private static Team team(Long id, String name, Track track) {
        Team t = new Team();
        t.setId(id);
        t.setName(name);
        t.setTrack(track);
        t.setStatus(TeamStatus.ACTIVE);
        t.setTeamMembers(new ArrayList<>());
        return t;
    }

    private static void addMember(Team team, User u) {
        TeamMember m = new TeamMember();
        m.setTeam(team);
        m.setUser(u);
        team.getTeamMembers().add(m);
    }

    private static Track track(Long id, String name) {
        Track t = new Track();
        t.setId(id);
        t.setName(name);
        return t;
    }

    private static User user(Long id, String username, Role role) {
        User u = new User();
        u.setId(id);
        u.setUsername(username);
        u.setRole(role);
        return u;
    }
}
