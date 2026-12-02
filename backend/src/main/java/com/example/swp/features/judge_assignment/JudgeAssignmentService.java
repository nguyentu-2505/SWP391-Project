package com.example.swp.features.judge_assignment;

import org.springframework.transaction.annotation.Transactional;

import com.example.swp.exception.ResourceNotFoundException;
import com.example.swp.features.judge_assignment.dto.request.AssignJudgeRequest;
import com.example.swp.features.judge_assignment.dto.response.JudgeAssignmentResponse;
import com.example.swp.features.round.Round;
import com.example.swp.features.round.RoundRepository;
import com.example.swp.features.track.Track;
import com.example.swp.features.track.TrackRepository;
import com.example.swp.features.track.TrackMentorRepository;
import com.example.swp.features.user.User;
import com.example.swp.features.user.UserRepository;
import com.example.swp.features.user.Role;
import com.example.swp.features.audit_log.AuditLogService;
import com.example.swp.features.notification.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

@Service
@Transactional
@RequiredArgsConstructor
@SuppressWarnings("null")
public class JudgeAssignmentService {

    private final JudgeAssignmentRepository assignmentRepository;
    private final UserRepository userRepository;
    private final RoundRepository roundRepository;
    private final TrackRepository trackRepository;
    private final TrackMentorRepository trackMentorRepository;
    private final AuditLogService auditLogService;
    private final NotificationService notificationService;
    private final com.example.swp.features.hackathon_event.EventAccessGuard eventAccessGuard;

    public JudgeAssignmentResponse assignJudge(AssignJudgeRequest request) {
        User judge = userRepository.findById(request.getJudgeId())
                .orElseThrow(() -> new ResourceNotFoundException("Judge not found"));

        if (judge.getRole() != Role.JUDGE && judge.getRole() != Role.GUEST_JUDGE) {
            throw new IllegalArgumentException(
                "User '" + judge.getUsername() + "' is not a judge. Current role: " + judge.getRole()
            );
        }
        
        Round round = roundRepository.findById(request.getRoundId())
                .orElseThrow(() -> new ResourceNotFoundException("Round not found"));
        eventAccessGuard.requireCanManage(round.getHackathonEvent());

        Track track = null;
        if (request.getTrackId() != null) {
            track = trackRepository.findById(request.getTrackId())
                    .orElseThrow(() -> new ResourceNotFoundException("Track not found"));

            // Đảm bảo Track này thuộc Event của Round
            if (track.getHackathonEvent() == null || !track.getHackathonEvent().getId().equals(round.getHackathonEvent().getId())) {
                throw new IllegalArgumentException("Track does not belong to the hackathon event of this round.");
            }

            if (trackMentorRepository.existsByTrackIdAndMentorId(track.getId(), judge.getId())) {
                throw new IllegalStateException("User is already assigned as a mentor for this track, so they cannot be assigned to grade it.");
            }

            if (assignmentRepository.existsByJudgeIdAndRoundIdAndTrackId(judge.getId(), round.getId(), track.getId())) {
                throw new IllegalStateException("Judge is already assigned to this track in this round.");
            }
        } else {
            if (trackMentorRepository.existsByEventIdAndMentorId(round.getHackathonEvent().getId(), judge.getId())) {
                throw new IllegalStateException("User is already assigned as a mentor for one or more tracks in this event, so they cannot be assigned as an event-wide judge.");
            }

            if (assignmentRepository.existsByJudgeIdAndRoundIdAndTrackIdIsNull(judge.getId(), round.getId())) {
                throw new IllegalStateException("Judge is already assigned to all tracks in this round.");
            }
        }

        User assigner = getCurrentUser();

        JudgeAssignment assignment = JudgeAssignment.builder()
                .judge(judge)
                .round(round)
                .track(track)
                .organizer(assigner)
                .status(JudgeAssignmentStatus.ASSIGNED)
                .assignedAt(java.time.LocalDateTime.now())
                .build();
        
        JudgeAssignment savedAssignment = assignmentRepository.save(assignment);
        auditLogService.logAction(
            "ASSIGN_JUDGE",
            "JUDGE_ASSIGNMENT",
            savedAssignment.getId(),
            null,
            "Assigned judge " + judge.getUsername() + " to round " + round.getName(),
            round.getHackathonEvent().getId()
        );

        String trackName = track != null ? track.getName() : "All Tracks";
        notificationService.createNotification(
            judge,
            "Judge Assignment",
            "You have been assigned to grade " + trackName + " in round '" + round.getName() + "'.",
            "JUDGE_ASSIGNMENT",
            "ROUND",
            round.getId()
        );

        return mapToResponse(savedAssignment);
    }

    public List<JudgeAssignmentResponse> getAssignmentsForJudge(Long judgeId) {
        boolean limitToOwnEvents = eventAccessGuard.isCurrentUserOrganizer();
        Long currentUserId = limitToOwnEvents ? getCurrentUser().getId() : null;
        return assignmentRepository.findByJudgeId(judgeId).stream()
            // An organizer only sees assignments in events they organize
            .filter(a -> !limitToOwnEvents || (a.getRound().getHackathonEvent().getOrganizer() != null
                    && a.getRound().getHackathonEvent().getOrganizer().getId().equals(currentUserId)))
            .map(this::mapToResponse)
            .collect(Collectors.toList());
    }
    
    public List<JudgeAssignmentResponse> getMyAssignments() {
        User currentUser = getCurrentUser();
        return getAssignmentsForJudge(currentUser.getId());
    }

    public List<JudgeAssignmentResponse> getAssignmentsForRound(Long roundId) {
        eventAccessGuard.requireCanManageRound(roundId);
        return assignmentRepository.findByRoundId(roundId).stream()
            .map(this::mapToResponse)
            .collect(Collectors.toList());
    }

    public List<JudgeAssignmentResponse> getAssignmentsForEvent(Long eventId) {
        eventAccessGuard.requireCanManageEvent(eventId);
        return assignmentRepository.findByRoundHackathonEventId(eventId).stream()
            .map(this::mapToResponse)
            .collect(Collectors.toList());
    }

    @org.springframework.transaction.annotation.Transactional
    public void unassignJudge(Long assignmentId) {
        JudgeAssignment assignment = assignmentRepository.findById(assignmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Assignment not found"));
        eventAccessGuard.requireCanManage(assignment.getRound().getHackathonEvent());
        assignmentRepository.delete(assignment);
        auditLogService.logAction(
            "UNASSIGN_JUDGE",
            "JUDGE_ASSIGNMENT",
            assignmentId,
            "Judge " + assignment.getJudge().getUsername(),
            null,
            assignment.getRound().getHackathonEvent().getId()
        );

        String trackName = assignment.getTrack() != null ? assignment.getTrack().getName() : "All Tracks";
        notificationService.createNotification(
            assignment.getJudge(),
            "Judge Unassigned",
            "You have been unassigned from grading " + trackName + " in round '" + assignment.getRound().getName() + "'.",
            "JUDGE_UNASSIGNMENT",
            "ROUND",
            assignment.getRound().getId()
        );
    }

    private User getCurrentUser() {
        String username = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private JudgeAssignmentResponse mapToResponse(JudgeAssignment assignment) {
        return JudgeAssignmentResponse.builder()
                .id(assignment.getId())
                .judgeId(assignment.getJudge().getId())
                .judgeName(assignment.getJudge().getUsername())
                .roundId(assignment.getRound().getId())
                .roundName(assignment.getRound().getName())
                .trackId(assignment.getTrack() != null ? assignment.getTrack().getId() : null)
                .trackName(assignment.getTrack() != null ? assignment.getTrack().getName() : "All Tracks")
                .status(assignment.getStatus())
                .assignedAt(assignment.getAssignedAt())
                .build();
    }
}
