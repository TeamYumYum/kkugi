import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiError, request } from '../../../api/client';
import { clearSession, getSession } from '../../../api/session';
import LoginPage from './index';

/*
 * 실제 네트워크로 나가지 않게 공통 클라이언트의 `request`만 대체한다. 로그인 함수와 세션 저장은 실제 코드를 쓴다.
 */
vi.mock('/src/api/client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../../api/client')>()),
  request: vi.fn(),
}));

const loginEnvelope = {
  success: true,
  data: {
    accessToken: 'access',
    refreshToken: 'refresh',
    onboarded: false,
    memberId: 1,
    role: 'ADMIN',
  },
  error: null,
};

function renderAt(url: string) {
  const router = createMemoryRouter(
    [
      { path: '/login', element: <LoginPage /> },
      { path: '/admin', element: <h1>관리자 홈</h1> },
      { path: '/admin/correction-pairs/7', element: <h1>쌍 상세</h1> },
    ],
    { initialEntries: [url] },
  );
  render(<RouterProvider router={router} />);
  return router;
}

function submit(email: string) {
  fireEvent.change(screen.getByRole('textbox', { name: '이메일' }), { target: { value: email } });
  fireEvent.click(screen.getByRole('button', { name: '로그인' }));
}

beforeEach(() => {
  window.sessionStorage.clear();
  clearSession();
  vi.mocked(request).mockReset();
});

afterEach(cleanup);

describe('LoginPage', () => {
  // T12
  it('로그인하면 토큰과 역할을 sessionStorage에 두고 next 경로로 간다', async () => {
    vi.mocked(request).mockResolvedValue(loginEnvelope);
    const router = renderAt('/login?next=%2Fadmin%2Fcorrection-pairs%2F7');

    submit(' admin@kkugi.test ');

    expect(await screen.findByRole('heading', { name: '쌍 상세' })).toBeTruthy();
    expect(router.state.location.pathname).toBe('/admin/correction-pairs/7');
    expect(request).toHaveBeenCalledWith('/auth/login/dev', {
      method: 'POST',
      body: { email: 'admin@kkugi.test' },
      anonymous: true,
    });
    expect(getSession()).toEqual({ accessToken: 'access', refreshToken: 'refresh', role: 'ADMIN' });
    expect(JSON.parse(window.sessionStorage.getItem('kkugi.auth.session') ?? '{}').role).toBe(
      'ADMIN',
    );
  });

  // T12
  it.each(['https://evil.example', '//evil.example', '/login'])(
    'next가 앱 밖이거나 로그인 화면(%s)이면 관리자 홈으로 간다',
    async (next) => {
      vi.mocked(request).mockResolvedValue(loginEnvelope);
      const router = renderAt(`/login?next=${encodeURIComponent(next)}`);

      submit('admin@kkugi.test');

      expect(await screen.findByRole('heading', { name: '관리자 홈' })).toBeTruthy();
      expect(router.state.location.pathname).toBe('/admin');
    },
  );

  // T13
  it.each([
    [404, '개발용 로그인이 꺼져 있거나 서버에 닿지 못했어요. 서버 설정과 주소를 확인해 주세요.'],
    [400, '이메일 형식이 올바르지 않아요.'],
    [500, '로그인하지 못했어요. 잠시 뒤 다시 시도해 주세요.'],
  ])('로그인이 %i이면 안내를 보여 주고 이동하지 않는다', async (status, message) => {
    vi.mocked(request).mockRejectedValue(new ApiError(status, undefined));
    const router = renderAt('/login');

    submit('admin@kkugi.test');

    expect((await screen.findByRole('alert')).textContent).toBe(message);
    expect(router.state.location.pathname).toBe('/login');
    expect(getSession()).toBeNull();
  });

  // T16
  it('세션이 만료돼 왔으면 만료 안내를 한 번 보여 준다', () => {
    clearSession('expired');

    renderAt('/login');

    expect(screen.getByRole('status').textContent).toBe(
      '로그인이 만료됐어요. 다시 로그인해 주세요.',
    );
    cleanup();
    renderAt('/login');
    expect(screen.queryByRole('status')).toBeNull();
  });
});
