import api from './api';

const API_URL = '/tracks';

export interface Track {
    id: number;
    name: string;
    description: string;
}

export interface CreateTrackRequest {
    name: string;
    description: string;
    hackathonEventId: number;
}

const createTrack = async (track: CreateTrackRequest): Promise<Track> => {
    const response = await api.post(API_URL, track);
    return response.data.data;
};

const getTracksByHackathonEvent = async (hackathonEventId: number): Promise<Track[]> => {
    const response = await api.get(`${API_URL}/hackathon/${hackathonEventId}`);
    return response.data.data;
};

export const TrackService = {
    createTrack,
    getTracksByHackathonEvent,
};