package com.example.swp.features.round;

import com.example.swp.exception.ResourceNotFoundException;
import com.example.swp.features.audit_log.AuditLogService;
import com.example.swp.features.ranking.RankingService;
import com.example.swp.features.ranking.dto.TeamRankingResponse;
import com.example.swp.features.score.ScoreService;
import com.example.swp.features.team.Team;
import com.example.swp.features.team.TeamRepository;
import com.example.swp.features.team.TeamStatus;
import com.example.swp.features.user.Role;
import com.example.swp.features.user.User;
import com.example.swp.features.user.UserRepository;
import com.example.swp.features.hackathon_event.HackathonEvent;
import com.example.swp.features.hackathon_event.EventCompletionService;
import com.example.swp.features.hackathon_event.HackathonStatus;
import com.example.swp.features.notification.NotificationService;
import com.example.swp.features.team_member.TeamMember;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Single source of truth for moving teams from one round to the next.
 * Used both by the manual endpoint (POST /rounds/{id}/advance) and by {@link RoundScheduler}.
 */
@Slf4j
@Service
@Transactional
@RequiredArgsConstructor
@SuppressWarnings("null")
public class RoundAdvancementService {

    private final RoundRepository roundRepository;
    private final TeamRepository teamRepository;
    private final TeamRoundAdvancementRepository advancementRepository;
    private final RankingService rankingService;
    private final ScoreService scoreService;
    private final AuditLogService auditLogService;
    private final UserRepository userRepository;
    private final EventCompletionService eventCompletionService;
    private final com.example.swp.features.hackathon_event.EventAccessGuard eventAccessGuard;
    private final NotificationService notificationService;

    /**
     * Manual advancement triggered by an Admin/Organizer.
     */
    @Transactional
    public String advanceTeams(Long fromRoundId) {
        Round fromRound = roundRepository.findById(fromRoundId)
                .orElseThrow(() -> new ResourceNotFoundException("Round not found: " + fromRoundId));
        eventAccessGuard.requireCanManage(fromRound.getHackathonEvent());

        boolean hasEnded = Boolean.TRUE.equals(fromRound.getGradingEnded())
                || !LocalDateTime.now().isBefore(fromRound.getEndTime());
        if (!hasEnded) {
            throw new IllegalStateException("Cannot advance teams before the round has ended.");
        }

        if (advancementRepository.existsByFromRoundId(fromRoundId)) {
            throw new IllegalStateException("Teams have already been advanced for this round.");
        }

        return executeAdvancement(fromRound, getCurrentUser());
    }

    /**
     * Automatic advancement run by {@link RoundScheduler} once a round's grading period is over.
     * Runs in its own transaction so a failure only rolls back this round.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void autoAdvanceRound(Long roundId) {
        Round round = roundRepository.findById(roundId)
                .orElseThrow(() -> new ResourceNotFoundException("Round not found: " + roundId));

        HackathonStatus eventStatus = round.getHackathonEvent().getStatus();
        if (eventStatus == HackathonStatus.COMPLETED || eventStatus == HackathonStatus.CANCELLED) {
            log.info("Round {} belongs to a completed/cancelled event. Marking grading as ended.", roundId);
        } else if (advancementRepository.existsByFromRoundId(roundId)) {
            log.info("Round {} was already advanced manually. Marking grading as ended.", roundId);
        } else {
            scoreService.finalizeScores(roundId);
            try {
                String result = executeAdvancement(round, findSystemActor(round));
                log.info("Auto-advanced round {}: {}", roundId, result);
            } catch (IllegalStateException e) {
                // Nothing to advance (no rankings / no eligible teams): close the round anyway.
                log.warn("Round {} closed without advancement: {}", roundId, e.getMessage());
            }
        }

        round.setGradingEnded(true);
        roundRepository.save(round);
    }

    private String executeAdvancement(Round fromRound, User advancer) {
        List<Round> nextRounds = roundRepository.findByHackathonEventIdAndRoundOrder(
                fromRound.getHackathonEvent().getId(), fromRound.getRoundOrder() + 1);

        if (nextRounds.isEmpty()) {
            return completeEvent(fromRound);
        }

        if (fromRound.getAdvancementSlots() == null || fromRound.getAdvancementSlots() <= 0) {
            throw new IllegalStateException("Round does not have valid advancement slots defined.");
        }

        if (nextRounds.size() > 1) {
            throw new IllegalStateException("Ambiguous next round configuration. Multiple rounds found with the same order.");
        }
        Round toRound = nextRounds.get(0);

        List<TeamRankingResponse> rankings = rankingService.getRankingForRound(fromRound.getId());
        if (rankings == null || rankings.isEmpty()) {
            throw new IllegalStateException("Rankings are empty. Cannot advance teams.");
        }

        List<Long> teamIds = rankings.stream().map(TeamRankingResponse::getTeamId).collect(Collectors.toList());
        Map<Long, Team> teamMap = teamRepository.findAllById(teamIds).stream()
                .collect(Collectors.toMap(Team::getId, t -> t));

        List<TeamRoundAdvancement> advancements = new ArrayList<>();
        Map<Long, Integer> slotsFilledPerTrack = new HashMap<>();

        // Rankings are already sorted by track then rank: the top N of each track advance.
        for (TeamRankingResponse rankResponse : rankings) {
            Team team = teamMap.get(rankResponse.getTeamId());
            if (team == null || team.getStatus() == TeamStatus.DISQUALIFIED) {
                continue;
            }
            Long trackId = team.getTrack() != null ? team.getTrack().getId() : -1L;
            int currentSlots = slotsFilledPerTrack.getOrDefault(trackId, 0);

            if (currentSlots < fromRound.getAdvancementSlots()) {
                advancements.add(TeamRoundAdvancement.builder()
                        .team(team)
                        .fromRound(fromRound)
                        .toRound(toRound)
                        .advancedBy(advancer)
                        .build());
                slotsFilledPerTrack.put(trackId, currentSlots + 1);
            } else {
                team.setStatus(TeamStatus.DISQUALIFIED);
                team.setDisqualificationReason("Eliminated after " + fromRound.getName());
                team.setDisqualifiedAt(LocalDateTime.now());
                team.setDisqualifiedBy(advancer);
                teamRepository.save(team);

                notifyTeam(team, "Team Eliminated",
                        "Your team '" + team.getName() + "' has been eliminated after round '" + fromRound.getName() + "'.");
            }
        }

        if (advancements.isEmpty()) {
            throw new IllegalStateException("No eligible ACTIVE teams found to advance.");
        }

        try {
            advancementRepository.saveAll(advancements);
        } catch (DataIntegrityViolationException e) {
            throw new IllegalStateException("Teams have already been advanced for this round.");
        }

        String teamIdsStr = advancements.stream()
                .map(a -> String.valueOf(a.getTeam().getId()))
                .collect(Collectors.joining(","));

        auditLogService.logAction(
                "ADVANCE_ROUND",
                "ROUND",
                fromRound.getId(),
                "0",
                "Advanced Teams: [" + teamIdsStr + "] to Round " + toRound.getId(),
                fromRound.getHackathonEvent().getId());

        for (TeamRoundAdvancement adv : advancements) {
            notifyTeam(adv.getTeam(), "Round Advanced!",
                    "Congratulations! Your team '" + adv.getTeam().getName() + "' has advanced to '" + toRound.getName() + "'.");
        }

        return "Teams advanced successfully to the next round.";
    }

    /**
     * Last round finished: complete the event through the shared EventCompletionService
     * (final scores + COMPLETED status + top-3 results notification to participants).
     */
    private String completeEvent(Round finalRound) {
        HackathonEvent event = eventCompletionService.completeEvent(finalRound.getHackathonEvent());

        auditLogService.logAction(
                "COMPLETE_EVENT",
                "EVENT",
                event.getId(),
                "0",
                "Event completed. Final round: " + finalRound.getName() + " has ended. Final scores populated.",
                event.getId());

        return "Final round completed. Hackathon event marked as COMPLETED. Final scores updated.";
    }

    private void notifyTeam(Team team, String title, String message) {
        List<User> members = team.getTeamMembers().stream()
                .map(TeamMember::getUser)
                .collect(Collectors.toList());
        if (!members.isEmpty()) {
            notificationService.createNotifications(members, title, message, "TEAM_UPDATE", "TEAM", team.getId());
        }
    }

    /** The scheduler has no logged-in user: record the first admin (or the event organizer) as the actor. */
    private User findSystemActor(Round round) {
        return userRepository.findByRole(Role.ADMIN).stream()
                .findFirst()
                .orElse(round.getHackathonEvent().getOrganizer());
    }

    private User getCurrentUser() {
        String username = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("Current user not found"));
    }
}
