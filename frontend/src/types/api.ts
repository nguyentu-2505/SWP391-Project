// Shapes of the JSON returned by the backend (mirrors the *Response DTOs).
// Dates (LocalDateTime) arrive as ISO strings.

export interface RoundDto {
    id: number;
    name: string;
    description?: string;
    startTime: string;
    endTime: string;
    hackathonEventId?: number;
    advancementSlots?: number;
    gradingEndTime?: string;
    gradingEnded?: boolean;
    submissionDeadline?: string;
    roundOrder?: number;
}

export interface TrackDto {
    id: number;
    name: string;
    description?: string;
    hackathonEventId?: number;
}

export interface TrackMentorDto {
    id: number;
    trackId: number;
    trackName: string;
    mentorId: number;
    mentorUsername: string;
    mentorFullName?: string;
    mentorRole?: string;
    assignedById?: number;
    assignedAt?: string;
}

export interface CriterionDto {
    id: number;
    name: string;
    description?: string;
    maxScore: number;
    weight: number;
    hackathonEventId?: number;
    // Jackson serializes the Java field `isDefault` as `default`
    default?: boolean;
}

export interface PrizeDto {
    id: number;
    name: string;
    description?: string;
    hackathonEventId: number;
    trackId?: number;
    trackName?: string;
    winningTeamId?: number;
    winningTeamName?: string;
    rank?: number;
    cash?: number;
    hasCup?: boolean;
    hasCertificate?: boolean;
    cup?: string;
    certificate?: string;
    currency?: string;
}

export interface SubmissionDto {
    id: number;
    teamId: number;
    teamName?: string;
    roundId: number;
    roundName?: string;
    repositoryUrl?: string;
    demoUrl?: string;
    reportUrl?: string;
    submittedAt: string;
    version?: number;
    trackId?: number;
    trackName?: string;
    eventId?: number;
}

export interface ScoreDto {
    id: number;
    judgeId: number;
    submissionId: number;
    criterionId: number;
    scoreValue: number;
    comment?: string;
    // Jackson serializes the Java field `isFinalized` as `finalized`
    finalized?: boolean;
    isFinalized?: boolean;
    scoredAt?: string;
}

export interface CriterionScoreDto {
    criterionId: number;
    criterionName: string;
    averageScore: number;
    weight: number;
}

export interface TeamRankingDto {
    rank: number;
    teamId: number;
    teamName: string;
    projectName?: string;
    finalScore: number;
    trackId?: number;
    trackName?: string;
    criterionBreakdown?: CriterionScoreDto[];
    submittedAt?: string;
    manuallyAdjusted?: boolean;
    overrideReason?: string;
}

export interface TeamMemberInfoDto {
    userId: number;
    username: string;
    isLeader: boolean;
    fullName?: string;
    role?: string;
    id?: number;
}

export interface TeamDto {
    id: number;
    name: string;
    projectName?: string;
    projectDescription?: string;
    trackId?: number;
    trackName?: string;
    eventId?: number;
    status?: string;
    members?: TeamMemberInfoDto[];
    finalScore?: number;
    disqualificationReason?: string;
    currentRoundId?: number;
    currentRoundName?: string;
    currentRoundOrder?: number;
}

export interface GradingProgressDto {
    judgeId: number;
    judgeName: string;
    assignedSubmissions: number;
    gradedSubmissions: number;
    progressPercentage: number;
}
