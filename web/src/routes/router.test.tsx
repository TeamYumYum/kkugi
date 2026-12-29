import { cleanup, render, screen } from '@testing-library/react';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { request } from '../api/client';
import { useCurrentRole } from '../hooks/useCurrentRole';
import { routes } from './router';

vi.mock('/src/api/client', () => ({ request: vi.fn() }));
vi.mock('/src/hooks/useCurrentRole', () => ({ useCurrentRole: vi.fn(() => 'ADMIN') }));

function renderAt(url: string) {
  const router = createMemoryRouter(routes, { initialEntries: [url] });
  render(<RouterProvider router={router} />);
  return router;
}

afterEach(() => {
  cleanup();
  vi.mocked(request).mockClear();
  vi.mocked(useCurrentRole).mockReturnValue('ADMIN');
});

describe('router', () => {
  it('/는 레이아웃 없이 랜딩을 보여 준다', () => {
    renderAt('/');

    expect(screen.getByRole('heading', { level: 1, name: '꾸기' })).toBeTruthy();
    expect(screen.queryByRole('navigation', { name: '주 메뉴' })).toBeNull();
  });

  // 플랜 S15P31E101-287 T1
  it('/account-deletion은 로그인하지 않아도 메뉴 없이 계정 삭제 안내를 보여 준다', () => {
    vi.mocked(useCurrentRole).mockReturnValue(null);

    const router = renderAt('/account-deletion');

    expect(screen.getByRole('heading', { level: 1, name: '꾸기 계정 삭제 안내' })).toBeTruthy();
    expect(router.state.location.pathname).toBe('/account-deletion');
    expect(screen.queryByRole('heading', { name: '로그인' })).toBeNull();
    expect(screen.queryByRole('navigation', { name: '주 메뉴' })).toBeNull();
    expect(screen.queryByRole('navigation', { name: '관리자 메뉴' })).toBeNull();
    expect(request).not.toHaveBeenCalled();
  });

  // 플랜 S15P31E101-278 T1
  it('/privacy는 로그인하지 않아도 메뉴 없이 개인정보처리방침을 보여 준다', () => {
    vi.mocked(useCurrentRole).mockReturnValue(null);

    const router = renderAt('/privacy');

    expect(screen.getByRole('heading', { level: 1, name: '꾸기 개인정보처리방침' })).toBeTruthy();
    expect(router.state.location.pathname).toBe('/privacy');
    expect(screen.queryByRole('heading', { name: '로그인' })).toBeNull();
    expect(screen.queryByRole('navigation', { name: '주 메뉴' })).toBeNull();
    expect(screen.queryByRole('navigation', { name: '관리자 메뉴' })).toBeNull();
    expect(request).not.toHaveBeenCalled();
  });

  it('/dashboard는 대시보드 레이아웃 안에 홈 화면을 보여 준다', () => {
    renderAt('/dashboard');

    expect(screen.getByRole('navigation', { name: '주 메뉴' })).toBeTruthy();
    expect(screen.getByRole('heading', { level: 1, name: '대시보드 홈' })).toBeTruthy();
  });

  // 플랜 S15P31E101-205 T16
  it('/admin은 관리자 역할이면 관리자 레이아웃 안에 검수 목록을 보여 준다', () => {
    renderAt('/admin');

    expect(screen.getByRole('navigation', { name: '관리자 메뉴' })).toBeTruthy();
    expect(screen.getByRole('heading', { level: 1, name: '검수 목록' })).toBeTruthy();
  });

  // 플랜 S15P31E101-205 T16
  it('/admin/correction-pairs/:id는 관리자 레이아웃 안에 검수 상세를 보여 준다', () => {
    renderAt('/admin/correction-pairs/7');

    expect(screen.getByRole('navigation', { name: '관리자 메뉴' })).toBeTruthy();
    expect(screen.getByRole('heading', { level: 1, name: '검수 상세' })).toBeTruthy();
  });

  // 플랜 S15P31E101-266 T14
  it('/admin은 로그인 전이면 돌아올 경로를 담아 로그인 화면으로 보낸다', () => {
    vi.mocked(useCurrentRole).mockReturnValue(null);

    const router = renderAt('/admin?tab=1');

    expect(screen.getByRole('heading', { level: 1, name: '로그인' })).toBeTruthy();
    expect(router.state.location.pathname).toBe('/login');
    expect(router.state.location.search).toBe('?next=%2Fadmin%3Ftab%3D1');
    expect(screen.queryByRole('navigation', { name: '관리자 메뉴' })).toBeNull();
  });

  it('/admin은 관리자 역할이 아니면 거부 화면을 보여 주고 관리자 화면을 렌더하지 않는다', () => {
    vi.mocked(useCurrentRole).mockReturnValue('USER');

    renderAt('/admin');

    expect(screen.getByRole('heading', { level: 1, name: '접근 권한이 없습니다' })).toBeTruthy();
    expect(screen.queryByRole('heading', { name: '검수 목록' })).toBeNull();
    expect(screen.queryByRole('navigation', { name: '관리자 메뉴' })).toBeNull();
  });

  it('/passes는 로그인 전이면 결제 값이 담긴 경로를 기억하고 로그인 화면으로 보낸다', () => {
    vi.mocked(useCurrentRole).mockReturnValue(null);

    const router = renderAt('/passes/result?paymentKey=k&orderId=o&amount=3900');

    expect(router.state.location.pathname).toBe('/login');
    expect(new URLSearchParams(router.state.location.search).get('next')).toBe(
      '/passes/result?paymentKey=k&orderId=o&amount=3900',
    );
  });

  it('/passes는 회원만 연다', () => {
    renderAt('/passes');
    expect(screen.getByText('이 화면은 회원만 볼 수 있습니다.')).toBeTruthy();

    cleanup();
    vi.mocked(useCurrentRole).mockReturnValue('USER');
    vi.mocked(request).mockReturnValue(new Promise(() => {}));
    renderAt('/passes');
    expect(screen.getByRole('heading', { level: 1, name: 'AI 루틴 추천 이용권' })).toBeTruthy();
  });

  it('없는 경로는 메뉴 없이 404 화면과 홈 링크를 보여 준다', () => {
    renderAt('/no-such-page');

    expect(screen.getByRole('heading', { level: 1, name: 'Error 404' })).toBeTruthy();
    expect(screen.getByRole('img', { name: '꾸기' })).toBeTruthy();
    expect(screen.getByRole('link', { name: '홈' }).getAttribute('href')).toBe('/');
    expect(screen.queryByRole('navigation', { name: '주 메뉴' })).toBeNull();
  });

  it('화면을 그리다 오류가 나면 500 화면과 다시 시도 버튼을 보여 주고 오류 내용은 보이지 않는다', () => {
    // 라우터가 잡은 오류를 React와 react-router가 콘솔에 남기므로 테스트 출력에서만 감춘다
    const consoleError = vi.spyOn(console, 'error').mockImplementation(() => {});
    vi.mocked(useCurrentRole).mockImplementation(() => {
      throw new Error('역할 조회 실패: 내부 정보');
    });

    renderAt('/admin');

    expect(screen.getByRole('heading', { level: 1, name: 'Error 500' })).toBeTruthy();
    expect(screen.getByRole('button', { name: '다시 시도' })).toBeTruthy();
    expect(screen.getByRole('link', { name: '홈' }).getAttribute('href')).toBe('/');
    expect(screen.queryByText(/내부 정보/)).toBeNull();
    consoleError.mockRestore();
  });
});
