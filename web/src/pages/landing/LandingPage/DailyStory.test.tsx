import { act, cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import DailyStory from './DailyStory';

let top = 0;
let width = 1200;
let height = 1000;
let callback: FrameRequestCallback | undefined;
const motion = { moving: true, reduced: false, paused: false, setPaused: vi.fn() };
const advance = (progress: number, event = 'scroll') =>
  act(() => {
    top = -9000 * progress;
    fireEvent(window, new Event(event));
    callback?.(0);
  });
const scene = () => screen.getByRole('region', { name: '꾸기의 하루와 기록' });
const films = () => [...scene().querySelectorAll<HTMLVideoElement>('[data-story-card] video')];
const active = () => films().filter((video) => video.hasAttribute('src'));

beforeEach(() => {
  top = 0;
  width = 1200;
  height = 1000;
  vi.stubGlobal('IntersectionObserver', undefined);
  vi.stubGlobal('matchMedia', () => ({
    matches: false,
    addEventListener: vi.fn(),
    removeEventListener: vi.fn(),
  }));
  vi.spyOn(HTMLMediaElement.prototype, 'play').mockResolvedValue(undefined);
  vi.spyOn(HTMLMediaElement.prototype, 'pause').mockImplementation(() => {});
  vi.spyOn(HTMLMediaElement.prototype, 'load').mockImplementation(() => {});
  vi.spyOn(HTMLElement.prototype, 'offsetHeight', 'get').mockImplementation(function (
    this: HTMLElement,
  ) {
    return this.id === 'features' ? 10000 : 1000;
  });
  vi.spyOn(HTMLElement.prototype, 'clientWidth', 'get').mockImplementation(() => width);
  vi.spyOn(HTMLElement.prototype, 'clientHeight', 'get').mockImplementation(() => height);
  vi.spyOn(HTMLElement.prototype, 'getBoundingClientRect').mockImplementation(
    () => ({ top }) as DOMRect,
  );
  vi.stubGlobal('requestAnimationFrame', (fn: FrameRequestCallback) => {
    callback = fn;
    return 1;
  });
  vi.stubGlobal('cancelAnimationFrame', vi.fn());
});
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

describe('DailyStory', () => {
  it('식사·러닝·웨이트를 개별 장면으로 보여 주고 같은 영상 요소를 수집에 재사용한다', () => {
    render(<DailyStory motion={motion} />);
    advance(0);
    const originals = films().slice(0, 3);
    expect(active().map((v) => v.getAttribute('src'))).toEqual(['/lifestyle/salad.mp4']);
    advance(0.23);
    expect(active().map((v) => v.getAttribute('src'))).toEqual(['/lifestyle/trail-hd.mp4']);
    advance(0.38);
    expect(active().map((v) => v.getAttribute('src'))).toEqual(['/lifestyle/deadlift-hd.mp4']);
    advance(0.56);
    expect(active()).toHaveLength(3);
    expect(films().slice(0, 3)).toEqual(originals);
    expect(scene().style.getPropertyValue('--word')).toBe('0');
    advance(0.63);
    expect(active().length).toBeGreaterThan(3);
    expect(active().length).toBeLessThan(9);
    advance(0.85);
    expect(active()).toHaveLength(9);
    expect(scene().style.getPropertyValue('--gather')).toBe('1');
    expect(scene().style.getPropertyValue('--word')).toBe('0');
    advance(0.94);
    expect(Number(scene().style.getPropertyValue('--word'))).toBeGreaterThan(0);
    advance(1.3);
    expect(scene().style.getPropertyValue('--word')).toBe('1');
    expect(active().some((video) => video.getAttribute('src')?.includes('/day-'))).toBe(false);
    advance(0.23);
    expect(active().map((v) => v.getAttribute('src'))).toEqual(['/lifestyle/trail-hd.mp4']);
    expect(scene().style.getPropertyValue('--word')).toBe('0');
  });

  it('클립마다 다른 크기의 모자이크가 겹치지 않고 모이며 이동 중 비율을 유지한다', () => {
    render(<DailyStory motion={motion} />);
    advance(0.7);
    const cards = [...scene().querySelectorAll<HTMLElement>('[data-story-card]')];
    const rects = () =>
      cards.map((card) =>
        Object.fromEntries(
          ['x', 'y', 'w', 'h'].map((key) => [
            key,
            parseFloat(card.style.getPropertyValue(`--${key}`)),
          ]),
        ),
      );
    const floating = rects();
    advance(1);
    const assembled = rects();
    expect(new Set(assembled.map((r) => `${r.w}:${r.h}`)).size).toBeGreaterThan(5);
    floating.forEach((r, i) => expect(r.w / r.h).toBeCloseTo(assembled[i].w / assembled[i].h));
    const checkLayout = () => {
      const boxes = rects();
      boxes.forEach((a, i) => {
        expect(a.x).toBeGreaterThanOrEqual(0);
        expect(a.y).toBeGreaterThanOrEqual(0);
        expect(a.x + a.w).toBeLessThanOrEqual(width);
        expect(a.y + a.h).toBeLessThanOrEqual(height);
        boxes.slice(i + 1).forEach((b) => {
          expect(a.x + a.w <= b.x || b.x + b.w <= a.x || a.y + a.h <= b.y || b.y + b.h <= a.y).toBe(
            true,
          );
        });
      });
    };
    checkLayout();
    width = 375;
    height = 667;
    advance(1, 'resize');
    checkLayout();
    expect(new Set(rects().map((r) => `${r.w}:${r.h}`)).size).toBeGreaterThan(4);
    width = 667;
    height = 375;
    advance(0, 'resize');
    expect(parseFloat(cards[0].style.getPropertyValue('--w'))).toBeLessThan(width * 0.6);
    expect(parseFloat(cards[0].style.getPropertyValue('--h'))).toBeGreaterThan(height * 0.7);
  });

  it('정지와 움직임 감소에서는 모든 내용을 정적 문서로 보여 주고 영상을 받지 않는다', () => {
    const { rerender } = render(<DailyStory motion={{ ...motion, moving: false, paused: true }} />);
    advance(0);
    expect(scene().dataset.static).toBe('true');
    expect(screen.getAllByRole('article')).toHaveLength(3);
    expect(screen.getByRole('heading', { name: '꾸준히기록' })).toBeTruthy();
    expect(active()).toHaveLength(0);
    rerender(<DailyStory motion={{ ...motion, moving: false, reduced: true }} />);
    advance(0);
    expect(scene().dataset.static).toBe('true');
    expect(active()).toHaveLength(0);
    expect(scene().querySelectorAll('[data-story-card] img')).toHaveLength(9);
  });

  it('종료하면 예약 프레임과 스크롤 구독을 정리한다', () => {
    const remove = vi.spyOn(window, 'removeEventListener');
    const { unmount } = render(<DailyStory motion={motion} />);
    fireEvent.scroll(window);
    unmount();
    expect(cancelAnimationFrame).toHaveBeenCalledWith(1);
    expect(remove).toHaveBeenCalledWith('scroll', expect.any(Function));
    expect(remove).toHaveBeenCalledWith('resize', expect.any(Function));
  });
});
