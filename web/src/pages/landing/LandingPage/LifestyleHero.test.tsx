import { act, cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import LifestyleHero from './LifestyleHero';

let reduced = false;
const mediaEvents = new EventTarget();
const play = vi.fn().mockResolvedValue(undefined);
const pause = vi.fn();

beforeEach(() => {
  reduced = false;
  vi.stubGlobal('matchMedia', () => ({
    matches: reduced,
    addEventListener: mediaEvents.addEventListener.bind(mediaEvents),
    removeEventListener: mediaEvents.removeEventListener.bind(mediaEvents),
  }));
  vi.stubGlobal('IntersectionObserver', undefined);
  vi.spyOn(HTMLMediaElement.prototype, 'play').mockImplementation(play);
  vi.spyOn(HTMLMediaElement.prototype, 'pause').mockImplementation(pause);
  vi.spyOn(HTMLMediaElement.prototype, 'load').mockImplementation(() => {});
  vi.spyOn(document, 'visibilityState', 'get').mockReturnValue('visible');
});
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
  vi.clearAllMocks();
});

function currentHero() {
  return screen.getByRole('region', { name: '꾸준히 기록하다' });
}
function videos() {
  return [...currentHero().querySelectorAll('video')];
}

describe('LifestyleHero motion', () => {
  it('스크롤·역스크롤·크기 변경에 맞춰 열리고 범위를 벗어나도 문구 상태를 유지한다', () => {
    let top = 0;
    let height = 2400;
    let scheduled: FrameRequestCallback | undefined;
    vi.spyOn(HTMLElement.prototype, 'offsetHeight', 'get').mockImplementation(function (
      this: HTMLElement,
    ) {
      return this.id === 'intro' ? height : 900;
    });
    vi.spyOn(HTMLElement.prototype, 'getBoundingClientRect').mockImplementation(
      () => ({ top }) as DOMRect,
    );
    vi.stubGlobal('requestAnimationFrame', (callback: FrameRequestCallback) => {
      scheduled = callback;
      return 1;
    });
    const cancel = vi.fn();
    vi.stubGlobal('cancelAnimationFrame', cancel);
    const { unmount } = render(<LifestyleHero />);
    const hero = currentHero();
    expect(hero.style.getPropertyValue('--reveal')).toBe('0');
    expect(hero.style.getPropertyValue('--word')).toBe('0');
    const advance = (event: 'scroll' | 'resize') =>
      act(() => {
        fireEvent(window, new Event(event));
        scheduled?.(0);
      });
    top = -1000;
    advance('scroll');
    expect(hero.style.getPropertyValue('--spread')).toBe('1');
    expect(hero.style.getPropertyValue('--reveal')).toBe('1');
    expect(Number(hero.style.getPropertyValue('--word'))).toBeGreaterThan(0);
    expect(Number(hero.style.getPropertyValue('--word'))).toBeLessThan(1);
    height = 4900;
    advance('resize');
    expect(hero.style.getPropertyValue('--reveal')).toBe('0');
    top = 100;
    advance('scroll');
    expect(hero.style.getPropertyValue('--spread')).toBe('0');
    top = -10000;
    advance('scroll');
    expect(hero.style.getPropertyValue('--reveal')).toBe('1');
    expect(hero.style.getPropertyValue('--word')).toBe('1');
    height = 900;
    top = window.innerHeight;
    advance('resize');
    expect(hero.style.getPropertyValue('--reveal')).toBe('0');
    top = 0;
    advance('scroll');
    expect(hero.style.getPropertyValue('--reveal')).toBe('1');
    fireEvent.scroll(window);
    unmount();
    expect(cancel).toHaveBeenCalledWith(1);
  });

  it('정지와 재개 버튼이 프레임 이동과 영상 재생을 함께 제어한다', () => {
    render(<LifestyleHero />);
    expect(currentHero().dataset.moving).toBe('true');
    expect(play).toHaveBeenCalled();
    fireEvent.click(screen.getByRole('button', { name: '움직임 멈추기' }));
    expect(currentHero().dataset.moving).toBe('false');
    expect(currentHero().style.getPropertyValue('--reveal')).toBe('1');
    expect(videos().every((video) => !video.hasAttribute('src'))).toBe(true);
    expect(pause).toHaveBeenCalled();
    const calls = play.mock.calls.length;
    fireEvent.click(screen.getByRole('button', { name: '움직임 재생' }));
    expect(currentHero().dataset.moving).toBe('true');
    expect(play.mock.calls.length).toBeGreaterThan(calls);
  });

  it('처음부터 모션 감소가 설정되어 있으면 영상을 내려받지 않는다', () => {
    reduced = true;
    render(<LifestyleHero />);
    expect(currentHero().dataset.moving).toBe('false');
    expect(play).not.toHaveBeenCalled();
    expect(currentHero().dataset.reduced).toBe('true');
    expect(currentHero().style.getPropertyValue('--word')).toBe('1');
    expect(currentHero().style.getPropertyValue('--spread')).toBe('1');
    expect(videos().every((video) => !video.hasAttribute('src'))).toBe(true);
    expect(screen.getByRole('button', { name: '움직임 줄이기 적용 중' })).toHaveProperty(
      'disabled',
      true,
    );
  });

  it('실행 중 모션 감소를 켜면 소스를 해제하고 다시 끄면 재생한다', () => {
    render(<LifestyleHero />);
    act(() => {
      reduced = true;
      mediaEvents.dispatchEvent(new Event('change'));
    });
    expect(currentHero().dataset.moving).toBe('false');
    expect(videos().every((video) => !video.hasAttribute('src'))).toBe(true);
    act(() => {
      reduced = false;
      mediaEvents.dispatchEvent(new Event('change'));
    });
    expect(currentHero().dataset.moving).toBe('true');
    expect(videos().every((video) => video.hasAttribute('src'))).toBe(true);
  });

  it('숨겨진 탭은 멈추고 다시 보일 때 재생한다', () => {
    const visibility = vi.spyOn(document, 'visibilityState', 'get');
    render(<LifestyleHero />);
    act(() => {
      visibility.mockReturnValue('hidden');
      document.dispatchEvent(new Event('visibilitychange'));
    });
    expect(currentHero().dataset.moving).toBe('false');
    expect(videos().every((video) => !video.hasAttribute('src'))).toBe(true);
    act(() => {
      visibility.mockReturnValue('visible');
      document.dispatchEvent(new Event('visibilitychange'));
    });
    expect(currentHero().dataset.moving).toBe('true');
  });
});
