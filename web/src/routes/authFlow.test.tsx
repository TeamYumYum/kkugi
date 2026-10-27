import { act, cleanup, fireEvent, render, screen } from '@testing-library/react';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiError, request } from '../api/client';
import { clearSession, consumeExpiredNotice, getSession, saveSession } from '../api/session';
import { routes } from './router';

/*
 * 세션 → useCurrentRole → RequireRole 연결을 실제 코드로 본다(router.test.tsx는 역할 훅을 대역으로 둔다).
 * 네트워크로 나가지 않게 공통 클라이언트의 `request`만 대체한다.
 */
vi.mock('/src/api/client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../api/client')>()),
  request: vi.fn(),
}));

function renderAt(url: string) {
  const router = createMemoryRouter(routes, { initialEntries: [url] });
  render(<RouterProvider router={router} />);
  return router;
}

beforeEach(() => {
  window.sessionStorage.clear();
  clearSession();
  vi.mocked(request).mockReset();
});

afterEach(cleanup);

describe('인증 흐름', () => {
  // 리뷰 U2: 재발급 실패로 세션이 지워지면 관리자 화면이 다시 그려져 로그인 화면과 만료 안내로 간다
  it('관리자 화면에서 세션이 만료되면 돌아올 경로를 담아 로그인 화면으로 가고 만료 안내를 보여 준다', async () => {
    saveSession({ accessToken: 'a', refreshToken: 'r', role: 'ADMIN' });
    const router = renderAt('/admin');
    expect(screen.getByRole('heading', { level: 1, name: '검수 목록' })).toBeTruthy();

    act(() => clearSession('expired'));

    expect(await screen.findByRole('heading', { level: 1, name: '로그인' })).toBeTruthy();
    expect(router.state.location.search).toBe('?next=%2Fadmin');
    expect(screen.getByRole('status').textContent).toBe(
      '로그인이 만료됐어요. 다시 로그인해 주세요.',
    );
    expect(document.activeElement).toBe(screen.getByRole('status'));
  });

  // 리뷰 U6: USER는 거부 화면에서 로그아웃하고 다른 계정으로 로그인한다
  it('USER는 거부 화면에서 다른 계정으로 로그인을 누르면 세션을 지우고 로그인 화면으로 간다', async () => {
    vi.mocked(request).mockResolvedValue(undefined);
    saveSession({ accessToken: 'a', refreshToken: 'r', role: 'USER' });
    const router = renderAt('/admin');

    fireEvent.click(screen.getByRole('button', { name: '다른 계정으로 로그인' }));

    expect(await screen.findByRole('heading', { level: 1, name: '로그인' })).toBeTruthy();
    expect(router.state.location.pathname).toBe('/login');
    expect(request).toHaveBeenCalledWith('/auth/logout', { method: 'POST' });
    expect(getSession()).toBeNull();
  });

  // 리뷰 U5: 로그아웃 중에 재발급이 실패해 만료로 표시돼도 로그아웃이면 만료 안내를 남기지 않는다
  it('로그아웃 요청 중 세션이 만료로 지워져도 로그아웃 뒤에는 만료 안내가 없다', async () => {
    // 첫 화면(검수 목록)의 조회는 빈 결과로 두고, 로그아웃 요청에서만 재발급 실패로 세션이 지워진다
    vi.mocked(request).mockImplementation(async (path: string) => {
      if (path !== '/auth/logout') {
        return { success: true, data: { items: [], page: 0, size: 20, totalElements: 0 } };
      }
      clearSession('expired');
      throw new ApiError(401, undefined);
    });
    saveSession({ accessToken: 'a', refreshToken: 'r', role: 'ADMIN' });
    renderAt('/admin');

    fireEvent.click(screen.getByRole('button', { name: '로그아웃' }));

    expect(await screen.findByRole('heading', { level: 1, name: '로그인' })).toBeTruthy();
    expect(screen.queryByRole('status')).toBeNull();
    expect(consumeExpiredNotice()).toBe(false);
  });
});
