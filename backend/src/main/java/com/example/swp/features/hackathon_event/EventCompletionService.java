package com.example.swp.features.hackathon_event;

import com.example.swp.features.hackathon_event.event.HackathonCompletedEvent;
import com.example.swp.features.ranking.RankingService;
import com.example.swp.features.ranking.dto.TeamRankingResponse;
import com.example.swp.features.round.Round;
import com.example.swp.features.round.RoundRepository;
import com.example.swp.features.team.Team;
import com.example.swp.features.team.TeamRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * The one place that marks a hackathon as COMPLETED.
 *
 * Used both when the organizer changes the status manually and when the last round
 * is advanced (manually or by the scheduler), so every path:
 *  1. stores each team's final score (from the final round ranking),
 *  2. sets the event status to COMPLETED,
 *  3. publishes {@link HackathonCompletedEvent} so the top-3 results are sent to participants.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@SuppressWarnings("null")
public class EventCompletionService {

    private final HackathonEventRepository hackathonEventRepository;
    private final RoundRepository roundRepository;
    private final RankingService rankingService;
    private final TeamRepository teamRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public HackathonEvent completeEvent(HackathonEvent event) {
        List<TeamRankingResponse> finalRankings = List.of();
        Optional<Round> finalRound = roundRepository.findTopByHackathonEventIdOrderByRoundOrderDesc(event.getId());
        if (finalRound.isPresent()) {
            finalRankings = rankingService.getRankingForRound(finalRound.get().getId());
            storeFinalScores(finalRankings);
        } else {
            log.warn("Event id={} completed but has no rounds — no final scores / ranking notification", event.getId());
        }

        event.setStatus(HackathonStatus.COMPLETED);
        HackathonEvent saved = hackathonEventRepository.save(event);

        // Top 3 of every track (rankings are already sorted by track, then rank)
        List<TeamRankingResponse> podium = finalRankings.stream()
                .filter(r -> r.getRank() <= 3)
                .collect(Collectors.toList());

        // Handled by HackathonEventListener asynchronously AFTER the transaction commits
        eventPublisher.publishEvent(new HackathonCompletedEvent(saved.getId(), saved.getName(), podium));
        log.info("Event id={} completed: {} final scores stored, {} podium teams announced",
                saved.getId(), finalRankings.size(), podium.size());
        return saved;
    }

    private void storeFinalScores(List<TeamRankingResponse> rankings) {
        if (rankings == null || rankings.isEmpty()) {
            return;
        }
        List<Long> teamIds = rankings.stream().map(TeamRankingResponse::getTeamId).collect(Collectors.toList());
        List<Team> teams = teamRepository.findAllById(teamIds);
        Map<Long, Team> teamMap = teams.stream().collect(Collectors.toMap(Team::getId, t -> t));
        for (TeamRankingResponse rankResponse : rankings) {
            Team team = teamMap.get(rankResponse.getTeamId());
            if (team != null) {
                team.setFinalScore(rankResponse.getFinalScore());
            }
        }
        teamRepository.saveAll(teams);
    }
}
