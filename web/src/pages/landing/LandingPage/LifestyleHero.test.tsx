import { act, cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import LifestyleHero from './LifestyleHero';

let reduced = false;
let top = 0;
let height = 2400;
let duration = 6;
let seeking = false;
let scheduled: FrameRequestCallback | undefined;
const mediaEvents = new EventTarget();
const play = vi.fn();
const pause = vi.fn();
const flush = () =>
  act(() => {
    scheduled?.(0);
  });
const advance = (offset: number, event = 'scroll') => {
  top = offset;
  fireEvent(window, new Event(event));
  flush();
};
const hero = () => screen.getByRole('region', { name: '꾸기' });
const video = () => hero().querySelector('video')!;
const poster = () => hero().querySelector('img')!;

beforeEach(() => {
  reduced = false;
  top = 0;
  height = 2400;
  duration = 6;
  seeking = false;
  vi.stubGlobal('matchMedia', () => ({
    matches: reduced,
    addEventListener: mediaEvents.addEventListener.bind(mediaEvents),
    removeEventListener: mediaEvents.removeEventListener.bind(mediaEvents),
  }));
  vi.stubGlobal('IntersectionObserver', undefined);
  vi.spyOn(document, 'visibilityState', 'get').mockReturnValue('visible');
  vi.spyOn(HTMLMediaElement.prototype, 'play').mockImplementation(play);
  vi.spyOn(HTMLMediaElement.prototype, 'pause').mockImplementation(pause);
  vi.spyOn(HTMLMediaElement.prototype, 'load').mockImplementation(() => {});
  vi.spyOn(HTMLMediaElement.prototype, 'duration', 'get').mockImplementation(() => duration);
  vi.spyOn(HTMLMediaElement.prototype, 'seeking', 'get').mockImplementation(() => seeking);
  vi.spyOn(HTMLElement.prototype, 'offsetHeight', 'get').mockImplementation(function (
    this: HTMLElement,
  ) {
    return this.id === 'intro' ? height : 900;
  });
  vi.spyOn(HTMLElement.prototype, 'getBoundingClientRect').mockImplementation(
    () => ({ top }) as DOMRect,
  );
  vi.stubGlobal('requestAnimationFrame', (fn: FrameRequestCallback) => {
    scheduled = fn;
    return 1;
  });
  vi.stubGlobal('cancelAnimationFrame', vi.fn());
});
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
  vi.clearAllMocks();
});

describe('LifestyleHero video scrub', () => {
  it('자동 재생 없이 스크롤·역스크롤·리사이즈에 맞춰 영상 시점을 탐색한다', () => {
    render(<LifestyleHero />);
    expect(video().getAttribute('src')).toBe('/kkugi-house/reveal.mp4');
    fireEvent.loadedData(video());
    flush();
    expect(video().currentTime).toBe(0);
    expect(video().hidden).toBe(false);
    advance(-450);
    const middle = video().currentTime;
    expect(middle).toBeGreaterThan(1);
    expect(middle).toBeLessThan(3);
    advance(-1100);
    expect(video().currentTime).toBeGreaterThan(4);
    height = 4900;
    advance(-1100, 'resize');
    expect(video().currentTime).toBeLessThan(middle);
    advance(100);
    expect(video().currentTime).toBe(0);
    advance(-10000);
    expect(video().currentTime).toBeCloseTo(6 - 1 / 30);
    expect(play).not.toHaveBeenCalled();
  });

  it('로딩 전 스크롤과 진행 중인 seek를 모아 최신 위치만 탐색한다', () => {
    render(<LifestyleHero />);
    duration = Number.NaN;
    advance(-1000);
    expect(video().currentTime).toBe(0);
    duration = 6;
    fireEvent.loadedData(video());
    flush();
    const before = video().currentTime;
    seeking = true;
    advance(-1300);
    advance(-300);
    expect(video().currentTime).toBe(before);
    seeking = false;
    fireEvent.seeked(video());
    flush();
    expect(video().currentTime).toBeCloseTo(((0.2 - 0.03) / 0.85) * (6 - 1 / 30));
  });

  it('정지와 모션 감소는 소스를 해제하고 열린 집 이미지를 보여 준다', () => {
    render(<LifestyleHero />);
    fireEvent.click(screen.getByRole('button', { name: '움직임 멈추기' }));
    expect(hero().dataset.static).toBe('true');
    expect(video().hasAttribute('src')).toBe(false);
    expect(poster().getAttribute('src')).toBe('/kkugi-house/open.webp');
    expect(pause).toHaveBeenCalled();
    fireEvent.click(screen.getByRole('button', { name: '움직임 재생' }));
    expect(video().hasAttribute('src')).toBe(true);
    act(() => {
      reduced = true;
      mediaEvents.dispatchEvent(new Event('change'));
    });
    expect(video().hasAttribute('src')).toBe(false);
    expect(poster().getAttribute('src')).toBe('/kkugi-house/open.webp');
    act(() => {
      reduced = false;
      mediaEvents.dispatchEvent(new Event('change'));
    });
    expect(video().hasAttribute('src')).toBe(true);
  });

  it('처음부터 모션 감소가 설정되면 영상을 내려받지 않는다', () => {
    reduced = true;
    render(<LifestyleHero />);
    expect(video().hasAttribute('src')).toBe(false);
    expect(poster().getAttribute('src')).toBe('/kkugi-house/open.webp');
    expect(screen.getByRole('button', { name: '움직임 줄이기 적용 중' })).toHaveProperty(
      'disabled',
      true,
    );
  });

  it('탭을 숨기면 소스를 해제하고 돌아오면 현재 스크롤 위치를 복원한다', () => {
    const visibility = vi.spyOn(document, 'visibilityState', 'get');
    render(<LifestyleHero />);
    act(() => {
      visibility.mockReturnValue('hidden');
      document.dispatchEvent(new Event('visibilitychange'));
    });
    expect(video().hasAttribute('src')).toBe(false);
    top = -700;
    act(() => {
      visibility.mockReturnValue('visible');
      document.dispatchEvent(new Event('visibilitychange'));
    });
    fireEvent.loadedData(video());
    flush();
    expect(video().currentTime).toBeGreaterThan(3);
    expect(play).not.toHaveBeenCalled();
  });

  it('영상 오류에서는 꾸기가 보이는 끝 이미지를 남기고 종료 시 구독을 정리한다', () => {
    const remove = vi.spyOn(window, 'removeEventListener');
    const { unmount } = render(<LifestyleHero />);
    fireEvent.error(video());
    expect(video().hasAttribute('src')).toBe(false);
    expect(video().hidden).toBe(true);
    expect(poster().getAttribute('src')).toBe('/kkugi-house/open.webp');
    unmount();
    expect(cancelAnimationFrame).toHaveBeenCalled();
    expect(remove).toHaveBeenCalledWith('scroll', expect.any(Function));
    expect(remove).toHaveBeenCalledWith('resize', expect.any(Function));
  });
});
