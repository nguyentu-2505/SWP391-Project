import api from './api';

const API_URL = '/submissions';

export interface Submission {
    id: number;
    teamId: number;
    roundId: number;
    repositoryUrl: string;
    demoUrl: string;
    reportUrl: string;
    status: string;
    submittedAt: string;
}

export interface CreateSubmissionRequest {
    teamId: number;
    roundId: number;
    repositoryUrl: string;
    demoUrl: string;
    reportUrl: string;
}

const createSubmission = async (submission: CreateSubmissionRequest): Promise<Submission> => {
    const response = await api.post(API_URL, submission);
    return response.data.data;
};

const getSubmissionById = async (id: number): Promise<Submission> => {
    const response = await api.get(`${API_URL}/${id}`);
    return response.data.data;
};

const getSubmissionsByTeam = async (teamId: number): Promise<Submission[]> => {
    const response = await api.get(`${API_URL}/team/${teamId}`);
    return response.data.data;
};

const getSubmissionsByRound = async (roundId: number): Promise<Submission[]> => {
    const response = await api.get(`${API_URL}/round/${roundId}`);
    return response.data.data;
};

export const SubmissionService = {
    createSubmission,
    getSubmissionById,
    getSubmissionsByTeam,
    getSubmissionsByRound,
};