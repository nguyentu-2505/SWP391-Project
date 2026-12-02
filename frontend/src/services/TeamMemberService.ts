import api from './api';

const API_URL = '/team-members';

export interface TeamMember {
    id: number;
    userId: number;
    teamId: number;
    isLeader: boolean;
}

export interface AddTeamMemberRequest {
    userId: number;
    teamId: number;
    isLeader: boolean;
}

const addTeamMember = async (member: AddTeamMemberRequest): Promise<TeamMember> => {
    const response = await api.post(API_URL, member);
    return response.data.data;
};

const getTeamMembers = async (teamId: number): Promise<TeamMember[]> => {
    const response = await api.get(`${API_URL}/team/${teamId}`);
    return response.data.data;
};

const removeTeamMember = async (teamMemberId: number): Promise<void> => {
    await api.delete(`${API_URL}/${teamMemberId}`);
};

export const TeamMemberService = {
    addTeamMember,
    getTeamMembers,
    removeTeamMember,
};
