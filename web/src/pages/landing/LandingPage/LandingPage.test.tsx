import { cleanup, render, screen, within } from '@testing-library/react';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { TEAM_BLOG_URL } from './content';
import LandingPage from './index';

vi.mock('/src/api/client', () => ({ request: vi.fn() }));

function renderPage() {
  const router = createMemoryRouter([{ path: '/', element: <LandingPage /> }], {
    initialEntries: ['/'],
  });
  render(<RouterProvider router={router} />);
}

afterEach(() => {
  cleanup();
});

describe('LandingPage', () => {
  it('인사말 제목과 소개, 시계, 기능 네 가지, 내려받기 섹션 제목을 순서대로 보여 준다', () => {
    renderPage();

    expect(screen.getByRole('heading', { level: 1, name: '뻐꾹! 꾸기예요' })).toBeTruthy();
    const titles = screen
      .getAllByRole('heading', { level: 2 })
      .map((heading) => heading.textContent);
    expect(titles).toEqual([
      '소개할게요!꾸준히 기록하는 친구, 꾸기',
      '때가 되면, 뻐꾹!',
      '사진 한 장이면 식사 기록 끝',
      '운동은 손목 위에서',
      '오늘 얼마나 남았는지 한눈에',
      '꾸준할수록 꾸기가 기뻐해요',
      '오늘부터 한 칸씩,꾸기와 함께해요',
    ]);
  });

  it('첫 장면에 꾸기 그림이 있고 장식 달력은 읽히지 않는다', () => {
    renderPage();

    const intro = screen.getByRole('region', { name: '뻐꾹! 꾸기예요' });
    expect(within(intro).getAllByRole('img')).toEqual([
      within(intro).getByRole('img', { name: '꾸기' }),
    ]);
  });

  it('머리글 메뉴는 소개, 기능, 내려받기 섹션을 가리킨다(좁은 화면에서는 내려받기만 보인다)', () => {
    renderPage();

    const nav = screen.getByRole('navigation', { name: '랜딩 메뉴' });
    const hrefs = within(nav)
      .getAllByRole('link', { hidden: true })
      .map((link) => [link.textContent, link.getAttribute('href')]);
    expect(hrefs).toEqual([
      ['소개', '#about'],
      ['기능', '#features'],
      ['앱 내려받기', '#download'],
    ]);
  });

  it('APK 주소가 없으면 비활성 버튼을 보이고, 팀 블로그는 새 탭으로 연다', () => {
    renderPage();

    const download = screen.getByRole('region', { name: '오늘부터 한 칸씩,꾸기와 함께해요' });
    expect(within(download).getByRole('button', { name: '곧 공개돼요' })).toHaveProperty(
      'disabled',
      true,
    );
    const blog = within(download).getByRole('link', { name: '팀 블로그' });
    expect(blog.getAttribute('href')).toBe(TEAM_BLOG_URL);
    expect(blog.getAttribute('target')).toBe('_blank');
    expect(blog.getAttribute('rel')).toContain('noopener');
  });
});
