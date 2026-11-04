import { cleanup, fireEvent, render, screen, within } from '@testing-library/react';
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
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

describe('LandingPage', () => {
  it('식사·달리기·웨이트와 알림·리포트, 내려받기를 순서대로 보여 준다', () => {
    renderPage();

    expect(screen.getByRole('heading', { level: 1, name: '꾸기' })).toBeTruthy();
    const titles = screen
      .getAllByRole('heading', { level: 2 })
      .map((heading) => heading.textContent);
    expect(titles).toEqual([
      '한 끼도,한 장으로.',
      '오늘도,내 페이스로.',
      '한 세트씩,더 단단하게.',
      '꾸준히기록',
      '기록할 때,꾸기가 톡.',
      '쌓인 기록을,한눈에.',
      '하루 곳곳에, 꾸기.',
      '오늘부터,꾸준히.',
    ]);
    const stories = screen.getAllByRole('article');
    expect(stories).toHaveLength(3);
    expect(
      within(stories[1]).getByRole('img', { name: '해안에서 자기 페이스로 함께 달리는 두 사람' }),
    ).toBeTruthy();
    expect(
      within(stories[1]).queryByRole('img', { name: '창가 헬스장에서 바벨을 들어 올리는 사람' }),
    ).toBeNull();
    expect(
      within(stories[2]).getByRole('img', { name: '창가 헬스장에서 바벨을 들어 올리는 사람' }),
    ).toBeTruthy();
  });

  it('알림과 리포트는 예시임을 표시하고 그래프 수치를 읽을 수 있다', () => {
    renderPage();
    expect(screen.getByText('주간 리포트가 도착했어요')).toBeTruthy();
    expect(screen.getByText('운동할 시간이에요')).toBeTruthy();
    expect(screen.getByText('오늘의 식사를 기록해요')).toBeTruthy();
    expect(screen.getByText('알림 예시')).toBeTruthy();
    expect(screen.getByText('리포트 예시')).toBeTruthy();
    expect(screen.getByRole('img', { name: /하루 섭취 예시.*목표 2100/ })).toBeTruthy();
    expect(screen.getByText('목표 범위 안 · ±10%')).toBeTruthy();
    expect(
      screen.getByRole('img', { name: /운동 기록 예시.*월요일, 수요일, 금요일/ }),
    ).toBeTruthy();
  });

  it('전체 움직임 정지는 실사 영상과 캐릭터 애니메이션에 함께 적용된다', () => {
    vi.stubGlobal('matchMedia', () => ({
      matches: false,
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
    }));
    vi.spyOn(HTMLMediaElement.prototype, 'play').mockResolvedValue(undefined);
    vi.spyOn(HTMLMediaElement.prototype, 'pause').mockImplementation(() => {});
    vi.spyOn(HTMLMediaElement.prototype, 'load').mockImplementation(() => {});
    renderPage();
    const day = screen.getByRole('region', { name: '꾸기의 하루와 기록' });
    const posters = [...day.querySelectorAll('img')].map((img) => img.getAttribute('src'));
    expect(posters).toContain('/lifestyle/deadlift-hd.webp');
    expect(posters.filter((src) => src?.includes('/day-'))).toHaveLength(0);
    const animatedDay = screen.getByRole('region', { name: '하루 곳곳에, 꾸기.' });
    expect(animatedDay.querySelectorAll('video')).toHaveLength(3);
    fireEvent.click(screen.getAllByRole('button', { name: '움직임 멈추기' })[0]);
    expect(document.querySelectorAll('video[src]')).toHaveLength(0);
    expect(screen.getByRole('img', { name: '휴대폰을 보며 웃는 꾸기' }).getAttribute('src')).toBe(
      '/kkugi/phone.webp',
    );
  });

  it('첫 장면은 문과 꾸기이며 확장 문구는 생활 세 장면 뒤에 온다', () => {
    renderPage();
    const intro = screen.getByRole('region', { name: '꾸기' });
    expect(within(intro).getByRole('img', { name: '문을 열고 등장하는 꾸기' })).toBeTruthy();
    expect(within(intro).queryByText('좋은 하루를, 꾸기와 꾸준히.')).toBeNull();
    expect(within(intro).queryByRole('heading', { name: '꾸준히기록' })).toBeNull();
    expect(screen.getByRole('heading', { name: '꾸준히기록' })).toBeTruthy();
  });

  it('머리글 메뉴는 소개, 기능, 내려받기 섹션을 가리킨다(좁은 화면에서는 내려받기만 보인다)', () => {
    renderPage();

    const nav = screen.getByRole('navigation', { name: '랜딩 메뉴' });
    const hrefs = within(nav)
      .getAllByRole('link', { hidden: true })
      .map((link) => link.getAttribute('href'));
    expect(hrefs).toEqual(['#about', '#features', '#download']);
    expect(within(nav).getByRole('link', { name: '소개' })).toBeTruthy();
    expect(within(nav).getByRole('link', { name: '기능' })).toBeTruthy();
    expect(within(nav).getByRole('link', { name: '앱 내려받기' })).toBeTruthy();
  });

  it('APK 주소가 없으면 비활성 버튼을 보이고, 팀 블로그는 새 탭으로 연다', () => {
    renderPage();

    const download = screen.getByRole('region', { name: /오늘부터,\s*꾸준히\./ });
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
