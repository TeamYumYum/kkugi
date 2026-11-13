import { cleanup, fireEvent, render, screen, within } from '@testing-library/react';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiError, request } from '../api/client';
import { getSession, saveSession } from '../api/session';
import AdminLayout from './AdminLayout';

vi.mock('/src/api/client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../api/client')>()),
  request: vi.fn(),
}));

function renderLayout(url = '/admin') {
  const router = createMemoryRouter(
    [
      {
        path: '/admin',
        element: <AdminLayout />,
        children: [
          { index: true, element: <p>본문</p> },
          { path: 'correction-pairs/:id', element: <p>상세</p> },
          { path: 'models', element: <p>모델</p> },
        ],
      },
      { path: '/login', element: <h1>로그인</h1> },
    ],
    { initialEntries: [url] },
  );
  render(<RouterProvider router={router} />);
  return router;
}

beforeEach(() => {
  window.sessionStorage.clear();
  saveSession({ accessToken: 'access', refreshToken: 'refresh', role: 'ADMIN' });
  vi.mocked(request).mockReset();
});

afterEach(cleanup);

describe('AdminLayout', () => {
  // 플랜 S15P31E101-293 T1
  it('옆 메뉴에서 지금 화면의 메뉴를 aria-current로 표시한다', () => {
    renderLayout();

    const menu = screen.getByRole('navigation', { name: '관리자 메뉴' });
    const links = within(menu).getAllByRole('link');
    expect(links.map((link) => link.textContent)).toEqual(['검수 목록', '모델 버전', '대시보드로']);
    expect(within(menu).getByRole('link', { name: '검수 목록' }).getAttribute('aria-current')).toBe(
      'page',
    );
    expect(
      within(menu).getByRole('link', { name: '대시보드로' }).getAttribute('aria-current'),
    ).toBeNull();
  });

  // 플랜 S15P31E101-655 T23
  it.each([
    ['/admin/correction-pairs/3', '검수 목록'],
    ['/admin/models', '모델 버전'],
  ])('%s에서는 %s 메뉴만 지금 메뉴다', (url, current) => {
    renderLayout(url);

    const menu = screen.getByRole('navigation', { name: '관리자 메뉴' });
    const active = within(menu)
      .getAllByRole('link')
      .filter((link) => link.getAttribute('aria-current') === 'page');
    expect(active.map((link) => link.textContent)).toEqual([current]);
    expect(within(menu).getByRole('link', { name: '모델 버전' }).getAttribute('href')).toBe(
      '/admin/models',
    );
  });

  // 플랜 S15P31E101-266 T15
  it.each([
    ['서버가 성공하면', () => vi.mocked(request).mockResolvedValue(undefined)],
    ['서버가 실패해도', () => vi.mocked(request).mockRejectedValue(new ApiError(500, undefined))],
  ])('로그아웃하면 %s 세션을 지우고 로그인 화면으로 간다', async (_, arrange) => {
    arrange();
    const router = renderLayout();

    fireEvent.click(screen.getByRole('button', { name: '로그아웃' }));

    expect(await screen.findByRole('heading', { name: '로그인' })).toBeTruthy();
    expect(router.state.location.pathname).toBe('/login');
    expect(request).toHaveBeenCalledWith('/auth/logout', { method: 'POST' });
    expect(getSession()).toBeNull();
    expect(window.sessionStorage.getItem('kkugi.auth.session')).toBeNull();
  });
});
