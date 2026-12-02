// Backend API base URL, e.g. http://localhost:8080/api/v1.
// Override with VITE_API_URL in frontend/.env.
export const API_BASE_URL: string = (
    import.meta.env.VITE_API_URL || 'http://localhost:8080/api/v1'
).replace(/\/+$/, '');

// Backend origin (scheme + host + port), used for non-API routes such as OAuth2 login.
export const BACKEND_ORIGIN: string = new URL(API_BASE_URL).origin;
