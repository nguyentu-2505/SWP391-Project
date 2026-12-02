// Typed view of an error thrown by axios / the backend (ApiResponse with an ApiError body).
export interface ApiError {
    message?: string;
    response?: {
        status?: number;
        data?: {
            message?: string;
            error?: {
                code?: string;
                message?: string;
            };
        };
    };
}

/** Converts whatever was thrown into a typed ApiError (use in `catch (caught)` blocks). */
export const toApiError = (caught: unknown): ApiError => {
    if (typeof caught === 'object' && caught !== null) {
        return caught as ApiError;
    }
    return { message: String(caught) };
};
