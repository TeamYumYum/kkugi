import { act, cleanup, render, screen } from '@testing-library/react';
import { useRef } from 'react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { useScrollProgress } from './useScrollProgress';

function Fixture({ steps }: { steps?: number }) {
  const trackRef = useRef<HTMLElement>(null);
  useScrollProgress(trackRef, steps);
  return <section ref={trackRef} aria-label="장면" />;
}

function track() {
  return screen.getByRole('region', { name: '장면' });
}

/** 트랙 높이 3000, 화면 높이 1000이면 트랙 위쪽이 -2000에 닿을 때 진행률이 1이다 */
function placeTrack(top: number) {
  vi.spyOn(HTMLElement.prototype, 'getBoundingClientRect').mockReturnValue({
    top,
    height: 3000,
  } as DOMRect);
}

beforeEach(() => {
  vi.stubGlobal('innerHeight', 1000);
  vi.stubGlobal(
    'matchMedia',
    vi.fn(() => ({ matches: false })),
  );
  vi.stubGlobal('requestAnimationFrame', (callback: FrameRequestCallback) => {
    callback(0);
    return 1;
  });
});

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

describe('useScrollProgress', () => {
  it('트랙이 화면을 지나간 비율을 --p에 쓴다', () => {
    placeTrack(-500);

    render(<Fixture />);

    expect(track().style.getPropertyValue('--p')).toBe('0.2500');
  });

  it('트랙이 아직 화면 위에 닿지 않았으면 0, 다 지나갔으면 1로 자른다', () => {
    placeTrack(400);
    render(<Fixture />);
    expect(track().style.getPropertyValue('--p')).toBe('0.0000');

    placeTrack(-2600);
    act(() => {
      window.dispatchEvent(new Event('scroll'));
    });
    expect(track().style.getPropertyValue('--p')).toBe('1.0000');
  });

  it('단계 수를 주면 진행률에 맞는 단계를 data-step에 쓰고 마지막 단계를 넘지 않는다', () => {
    placeTrack(-1100);
    render(<Fixture steps={4} />);
    expect(track().dataset.step).toBe('2');

    placeTrack(-2000);
    act(() => {
      window.dispatchEvent(new Event('scroll'));
    });
    expect(track().dataset.step).toBe('3');
  });

  it('모션 감소 설정이면 스크롤과 상관없이 진행률을 1로 둔다', () => {
    placeTrack(400);
    vi.stubGlobal(
      'matchMedia',
      vi.fn((query: string) => ({ matches: query === '(prefers-reduced-motion: reduce)' })),
    );

    render(<Fixture steps={4} />);

    expect(track().style.getPropertyValue('--p')).toBe('1.0000');
    expect(track().dataset.step).toBe('3');
  });
});
