import api from './api';

const API_URL = '/rounds';

export interface Round {
    id: number;
    name: string;
    description: string;
    startTime: string;
    endTime: string;
    gradingEndTime?: string;
    gradingEnded?: boolean;
}

export interface CreateRoundRequest {
    name: string;
    description: string;
    startTime: string;
    endTime: string;
    hackathonEventId: number;
}

const createRound = async (round: CreateRoundRequest): Promise<Round> => {
    const response = await api.post(API_URL, round);
    return response.data.data;
};

const getRoundsByHackathonEvent = async (hackathonEventId: number): Promise<Round[]> => {
    const response = await api.get(`${API_URL}/hackathon/${hackathonEventId}`);
    return response.data.data;
};

export const RoundService = {
    createRound,
    getRoundsByHackathonEvent,
};