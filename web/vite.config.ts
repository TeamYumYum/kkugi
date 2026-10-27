import react from '@vitejs/plugin-react';
import { loadEnv } from 'vite';
import { defineConfig } from 'vitest/config';

/*
 * 개발 서버(`npm run dev`)만 `/api`를 backend로 넘긴다. backend에 CORS 설정이 없어 같은 출처로 보내야 하기 때문이다.
 * 대상은 `DEV_PROXY_TARGET`(기본 http://localhost:8080)이다. `VITE_` 접두사가 없어 빌드 결과에 들어가지 않는다.
 * 빌드한 웹은 nginx가 같은 출처로 `/api/`를 넘기므로 이 설정을 쓰지 않는다(S15P31E101-266).
 */
export default defineConfig(({ mode }) => ({
  plugins: [react()],
  server: {
    proxy: {
      '/api': loadEnv(mode, process.cwd(), '').DEV_PROXY_TARGET || 'http://localhost:8080',
    },
  },
  test: {
    environment: 'jsdom',
    include: ['src/**/*.{test,spec}.{ts,tsx}'],
    css: true,
  },
}));
