import api from './api';
import type { TeamDto } from '../types/api';

const API_URL = '/teams';

export interface Team extends TeamDto {
    description?: string;
}

export interface CreateTeamRequest {
    name: string;
    projectName?: string;
    projectDescription?: string;
    trackId: number;
    eventId: number;
}

const createTeam = async (team: CreateTeamRequest): Promise<Team> => {
    const response = await api.post(API_URL, team);
    return response.data.data;
};

const getTeamById = async (id: number): Promise<Team> => {
    const response = await api.get(`${API_URL}/${id}`);
    return response.data.data;
};

const getTeamsByTrack = async (trackId: number): Promise<Team[]> => {
    const response = await api.get(`${API_URL}/track/${trackId}`);
    return response.data.data;
};

const getAllTeams = async (): Promise<Team[]> => {
    const response = await api.get(`${API_URL}?size=1000`);
    return response.data.data.content || response.data.data;
};

export const TeamService = {
    createTeam,
    getTeamById,
    getTeamsByTrack,
    getAllTeams,
};