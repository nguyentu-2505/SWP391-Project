import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'

// The frontend calls the backend directly (see src/services/config.ts / VITE_API_URL),
// so no dev-server proxy is needed.
export default defineConfig({
  plugins: [
    react(),
    tailwindcss(),
  ],
})
