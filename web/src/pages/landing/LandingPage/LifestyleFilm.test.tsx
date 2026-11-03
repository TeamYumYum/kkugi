import { act, cleanup, fireEvent, render, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import LifestyleFilm from './LifestyleFilm';

let intersect: (visible: boolean) => void;
const disconnect = vi.fn();
const play = vi.fn<() => Promise<void>>();
const pause = vi.fn();
const load = vi.fn();

beforeEach(() => {
  play.mockResolvedValue();
  vi.spyOn(HTMLMediaElement.prototype, 'play').mockImplementation(play);
  vi.spyOn(HTMLMediaElement.prototype, 'pause').mockImplementation(pause);
  vi.spyOn(HTMLMediaElement.prototype, 'load').mockImplementation(load);
  vi.stubGlobal(
    'IntersectionObserver',
    class {
      constructor(callback: IntersectionObserverCallback) {
        intersect = (visible) =>
          callback(
            [{ isIntersecting: visible } as IntersectionObserverEntry],
            this as unknown as IntersectionObserver,
          );
      }
      observe() {}
      disconnect = disconnect;
    },
  );
});
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
  vi.clearAllMocks();
});

describe('LifestyleFilm', () => {
  it('화면 안에서만 소스를 받고 재생하며, 이탈과 해제 시 멈춘다', () => {
    const { container, unmount } = render(<LifestyleFilm clip="salad" moving />);
    const video = container.querySelector('video')!;
    expect(video.hasAttribute('src')).toBe(false);
    act(() => intersect(true));
    expect(video.getAttribute('src')).toBe('/lifestyle/salad.mp4');
    expect(play).toHaveBeenCalledTimes(1);
    fireEvent.playing(video);
    expect(video.hidden).toBe(false);
    act(() => intersect(false));
    expect(video.hidden).toBe(true);
    expect(pause).toHaveBeenCalled();
    act(() => intersect(true));
    expect(play).toHaveBeenCalledTimes(2);
    unmount();
    expect(disconnect).toHaveBeenCalledTimes(1);
    expect(video.hasAttribute('src')).toBe(false);
    expect(load).toHaveBeenCalledTimes(1);
  });

  it.each(['reject', 'error'] as const)('재생 실패(%s) 후에도 포스터가 남는다', async (failure) => {
    if (failure === 'reject') play.mockRejectedValueOnce(new Error('Autoplay denied'));
    const { container } = render(<LifestyleFilm clip="hummus" moving />);
    const video = container.querySelector('video')!;
    act(() => intersect(true));
    if (failure === 'error') fireEvent.error(video);
    await waitFor(() => expect(pause).toHaveBeenCalled());
    expect(video.hidden).toBe(true);
    expect(container.querySelector('img')?.getAttribute('src')).toBe('/lifestyle/hummus.webp');
    act(() => {
      intersect(false);
      intersect(true);
    });
    expect(play).toHaveBeenCalledTimes(1);
  });

  it('화면 이탈에 따른 재생 취소가 다음 진입의 재생을 막지 않는다', async () => {
    let rejectPlay!: (reason: Error) => void;
    play.mockImplementationOnce(
      () =>
        new Promise<void>((_, reject) => {
          rejectPlay = reject;
        }),
    );
    render(<LifestyleFilm clip="gym" moving />);
    act(() => {
      intersect(true);
      intersect(false);
      intersect(true);
    });
    await act(async () => {
      rejectPlay(new DOMException('Paused', 'AbortError'));
    });
    act(() => intersect(true));
    expect(play).toHaveBeenCalledTimes(3);
  });
});
