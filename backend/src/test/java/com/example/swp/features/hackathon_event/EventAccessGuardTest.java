package com.example.swp.features.hackathon_event;

import com.example.swp.features.round.Round;
import com.example.swp.features.round.RoundRepository;
import com.example.swp.features.user.Role;
import com.example.swp.features.user.User;
import com.example.swp.features.user.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EventAccessGuardTest {

    private UserRepository userRepository;
    private HackathonEventRepository eventRepository;
    private RoundRepository roundRepository;
    private EventAccessGuard guard;

    private final User admin = user(1L, "admin", Role.ADMIN);
    private final User organizerA = user(2L, "organizer1", Role.ORGANIZER);
    private final User organizerB = user(3L, "organizer2", Role.ORGANIZER);
    private final User judge = user(4L, "judge1", Role.JUDGE);

    private final HackathonEvent eventOfA = event(10L, organizerA);

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        eventRepository = mock(HackathonEventRepository.class);
        roundRepository = mock(RoundRepository.class);
        guard = new EventAccessGuard(userRepository, eventRepository, roundRepository);

        for (User u : List.of(admin, organizerA, organizerB, judge)) {
            when(userRepository.findByUsername(u.getUsername())).thenReturn(Optional.of(u));
        }
        when(eventRepository.findById(10L)).thenReturn(Optional.of(eventOfA));
        Round round = new Round();
        round.setHackathonEvent(eventOfA);
        when(roundRepository.findById(100L)).thenReturn(Optional.of(round));
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void adminCanManageAnyEvent() {
        loginAs(admin);
        assertDoesNotThrow(() -> guard.requireCanManage(eventOfA));
        assertDoesNotThrow(() -> guard.requireCanManage(null));
    }

    @Test
    void organizerCanManageOwnEvent() {
        loginAs(organizerA);
        assertDoesNotThrow(() -> guard.requireCanManage(eventOfA));
        assertDoesNotThrow(() -> guard.requireCanManageEvent(10L));
        assertDoesNotThrow(() -> guard.requireCanManageRound(100L));
    }

    @Test
    void organizerCannotManageAnotherOrganizersEvent() {
        loginAs(organizerB);
        assertThrows(AccessDeniedException.class, () -> guard.requireCanManage(eventOfA));
        assertThrows(AccessDeniedException.class, () -> guard.requireCanManageEvent(10L));
        assertThrows(AccessDeniedException.class, () -> guard.requireCanManageRound(100L));
    }

    @Test
    void organizerCannotManageGlobalDataOrUnownedEvent() {
        loginAs(organizerA);
        assertThrows(AccessDeniedException.class, () -> guard.requireCanManage(null));
        assertThrows(AccessDeniedException.class, () -> guard.requireCanManage(event(11L, null)));
    }

    @Test
    void otherRolesAreDenied() {
        loginAs(judge);
        assertThrows(AccessDeniedException.class, () -> guard.requireCanManage(eventOfA));
    }

    @Test
    void scheduledTasksWithoutAuthenticationAreAllowed() {
        SecurityContextHolder.clearContext();
        assertDoesNotThrow(() -> guard.requireCanManage(eventOfA));
    }

    @Test
    void isCurrentUserOrganizerOnlyForOrganizers() {
        loginAs(organizerA);
        assertTrue(guard.isCurrentUserOrganizer());
        loginAs(admin);
        assertFalse(guard.isCurrentUserOrganizer());
    }

    private static void loginAs(User u) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(u.getUsername(), null, List.of()));
    }

    private static User user(Long id, String username, Role role) {
        User u = new User();
        u.setId(id);
        u.setUsername(username);
        u.setRole(role);
        return u;
    }

    private static HackathonEvent event(Long id, User organizer) {
        HackathonEvent e = new HackathonEvent();
        e.setId(id);
        e.setOrganizer(organizer);
        return e;
    }
}
