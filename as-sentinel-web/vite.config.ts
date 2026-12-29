import vue from '@vitejs/plugin-vue'
import { defineConfig } from 'vite'

export default defineConfig({
  plugins: [vue()],
  server: {
    watch: process.env.VITE_USE_POLLING === 'true' ? { usePolling: true } : undefined,
    proxy: {
      '/api': {
        target: process.env.AS_SENTINEL_CORE_URL ?? 'http://localhost:8080',
        changeOrigin: true,
      },
    },
  },
})
