package com.example.swp.features.hackathon_event;

import com.example.swp.exception.ResourceNotFoundException;
import com.example.swp.features.round.Round;
import com.example.swp.features.round.RoundRepository;
import com.example.swp.features.user.Role;
import com.example.swp.features.user.User;
import com.example.swp.features.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Central "who may manage this hackathon event" check.
 *
 * Rules:
 * - ADMIN may manage every event.
 * - ORGANIZER may only manage events whose organizer is themselves.
 * - Background jobs (no authenticated user, e.g. schedulers) are allowed.
 * - Anyone else is denied.
 * - Global data that belongs to no event (event == null, e.g. default criteria) is ADMIN only.
 */
@Component
@RequiredArgsConstructor
@SuppressWarnings("null")
public class EventAccessGuard {

    private final UserRepository userRepository;
    private final HackathonEventRepository hackathonEventRepository;
    private final RoundRepository roundRepository;

    @Transactional(readOnly = true)
    public void requireCanManage(HackathonEvent event) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth instanceof AnonymousAuthenticationToken || "system".equals(auth.getName())) {
            return; // scheduled / system tasks
        }

        User currentUser = userRepository.findByUsername(auth.getName())
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + auth.getName()));

        if (currentUser.getRole() == Role.ADMIN) {
            return;
        }

        boolean isOwner = currentUser.getRole() == Role.ORGANIZER
                && event != null
                && event.getOrganizer() != null
                && event.getOrganizer().getId().equals(currentUser.getId());
        if (!isOwner) {
            throw new AccessDeniedException(event == null
                    ? "Only an admin can manage data that does not belong to an event."
                    : "You can only manage hackathon events that you organize.");
        }
    }

    @Transactional(readOnly = true)
    public HackathonEvent requireCanManageEvent(Long eventId) {
        HackathonEvent event = hackathonEventRepository.findById(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Hackathon event not found: " + eventId));
        requireCanManage(event);
        return event;
    }

    @Transactional(readOnly = true)
    public Round requireCanManageRound(Long roundId) {
        Round round = roundRepository.findById(roundId)
                .orElseThrow(() -> new ResourceNotFoundException("Round not found: " + roundId));
        requireCanManage(round.getHackathonEvent());
        return round;
    }

    /** True when the current user is an ORGANIZER (not admin), i.e. results must be limited to own events. */
    @Transactional(readOnly = true)
    public boolean isCurrentUserOrganizer() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth instanceof AnonymousAuthenticationToken) {
            return false;
        }
        return userRepository.findByUsername(auth.getName())
                .map(u -> u.getRole() == Role.ORGANIZER)
                .orElse(false);
    }
}
