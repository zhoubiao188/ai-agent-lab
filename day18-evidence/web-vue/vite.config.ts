import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  plugins: [vue()],
  server: {
    fs: { allow: ['.', '../shared'] },
    port: 5173,
    proxy: { '/api': { target: 'http://127.0.0.1:18080', changeOrigin: true } }
  }
})
