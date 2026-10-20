import { cleanup, render, screen } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import KkugiPose from './KkugiPose';

const CHROME =
  'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36';
const IOS_SAFARI =
  'Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1';

function useBrowser(userAgent: string, reducedMotion = false) {
  vi.spyOn(window.navigator, 'userAgent', 'get').mockReturnValue(userAgent);
  vi.stubGlobal(
    'matchMedia',
    vi.fn((query: string) => ({
      matches: reducedMotion && query === '(prefers-reduced-motion: reduce)',
    })),
  );
}

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

describe('KkugiPose', () => {
  it('크롬 계열에서는 투명 WebM 영상을 정지 그림 포스터와 함께 보인다', () => {
    useBrowser(CHROME);
    vi.stubGlobal('IntersectionObserver', undefined);

    render(<KkugiPose pose="wave" alt="꾸기" width={457} height={480} index={2} />);

    const video = screen
      .getByRole('img', { name: '꾸기' })
      .querySelector('video') as HTMLVideoElement;
    expect(video.getAttribute('poster')).toBe('/kkugi/wave-poster.webp');
    expect(video.getAttribute('width')).toBe('581');
    expect(video.getAttribute('src')).toBe('/kkugi/wave-loop.webm');
    expect(video.getAttribute('data-index')).toBe('2');
    expect(video.muted).toBe(true);
  });

  it('크롬 계열에서 화면 가까이 오기 전에는 영상을 받지 않는다', () => {
    useBrowser(CHROME);
    vi.stubGlobal(
      'IntersectionObserver',
      vi.fn(function () {
        return { observe: vi.fn(), disconnect: vi.fn() };
      }),
    );

    render(<KkugiPose pose="wave" alt="꾸기" width={457} height={480} />);

    const video = screen.getByRole('img', { name: '꾸기' }).querySelector('video');
    expect(video?.hasAttribute('src')).toBe(false);
  });

  it('WebKit에서는 모션 감소가 아닐 때만 반복 애니메이션 WebP를 쓴다', () => {
    useBrowser(IOS_SAFARI);

    const { container } = render(
      <KkugiPose pose="wave" alt="꾸기" width={457} height={480} index={2} />,
    );

    const source = container.querySelector('picture > source');
    expect(source?.getAttribute('srcset')).toBe('/kkugi/wave-loop.webp');
    expect(source?.getAttribute('media')).toBe('(prefers-reduced-motion: no-preference)');
    const image = screen.getByRole('img', { name: '꾸기' });
    expect(image.getAttribute('src')).toBe('/kkugi/wave.webp');
    expect(image.getAttribute('loading')).toBe('lazy');
    expect(image.getAttribute('data-index')).toBe('2');
  });

  it('모션 감소 설정이면 브라우저와 상관없이 정지 그림만 보이고, lazy를 끄면 처음부터 받는다', () => {
    useBrowser(CHROME, true);

    const { container } = render(
      <KkugiPose pose="wave" alt="꾸기" width={457} height={480} lazy={false} />,
    );

    expect(container.querySelector('video, source')).toBeNull();
    const image = screen.getByRole('img', { name: '꾸기' });
    expect(image.getAttribute('src')).toBe('/kkugi/wave.webp');
    expect(image.hasAttribute('loading')).toBe(false);
  });
});
