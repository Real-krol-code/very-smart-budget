import { defineConfig } from 'vitest/config'
import { loadEnv } from 'vite'
import react from '@vitejs/plugin-react'

const { BACKEND_PORT } = loadEnv('development', '..', 'BACKEND_PORT')
const proxy = { '/v1': process.env.BACKEND_URL || 'http://127.0.0.1:' + (BACKEND_PORT || 8080) }
export default defineConfig({
  plugins: [react()],
  server: { proxy },
  preview: { proxy },
  test: { include: ['src/**/*.test.ts'] },
})
