package com.example.swp.features.round;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Every minute, closes rounds whose grading period is over and advances teams.
 * The advancement logic itself lives in {@link RoundAdvancementService}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RoundScheduler {

    private final RoundRepository roundRepository;
    private final RoundAdvancementService roundAdvancementService;

    @Scheduled(fixedRate = 60000) // Runs every minute
    public void checkAndAdvanceRounds() {
        List<Round> endedRounds = roundRepository.findByGradingEndTimeBeforeAndGradingEndedFalse(LocalDateTime.now());

        for (Round round : endedRounds) {
            log.info("Auto-advancing round: {}", round.getId());
            try {
                // Each round runs in its own transaction (REQUIRES_NEW).
                roundAdvancementService.autoAdvanceRound(round.getId());
            } catch (Exception e) {
                log.error("Failed to auto-advance round " + round.getId(), e);
            }
        }
    }
}
