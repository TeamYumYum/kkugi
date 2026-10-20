/*
 * 스크롤 장면의 진행률. 장면 트랙이 화면 위에 닿은 뒤 끝까지 지나가는 동안 0에서 1로 늘어나는 값을
 * 트랙의 CSS 변수 `--p`에 쓰고, `steps`를 주면 지금 단계(0부터)를 `data-step`에 쓴다. CSS가 이 값으로 연출을 계산한다.
 * 모션 감소 설정이면 진행률을 1로 고정해 마지막 모습만 보인다(DESIGN.md 8장).
 */
import { useEffect, type RefObject } from 'react';

const REDUCED_MOTION = '(prefers-reduced-motion: reduce)';

function prefersReducedMotion() {
  return typeof window.matchMedia === 'function' && window.matchMedia(REDUCED_MOTION).matches;
}

export function useScrollProgress(trackRef: RefObject<HTMLElement | null>, steps = 0) {
  useEffect(() => {
    const track = trackRef.current;
    if (!track) {
      return;
    }

    const write = (progress: number) => {
      track.style.setProperty('--p', progress.toFixed(4));
      if (steps > 0) {
        track.dataset.step = String(Math.min(steps - 1, Math.floor(progress * steps)));
      }
    };

    if (prefersReducedMotion()) {
      write(1);
      return;
    }

    let frame = 0;
    const update = () => {
      frame = 0;
      const rect = track.getBoundingClientRect();
      const distance = rect.height - window.innerHeight;
      write(distance > 0 ? Math.min(1, Math.max(0, -rect.top / distance)) : 1);
    };
    const schedule = () => {
      if (!frame) {
        frame = window.requestAnimationFrame(update);
      }
    };

    update();
    window.addEventListener('scroll', schedule, { passive: true });
    window.addEventListener('resize', schedule);
    return () => {
      window.cancelAnimationFrame(frame);
      window.removeEventListener('scroll', schedule);
      window.removeEventListener('resize', schedule);
    };
  }, [trackRef, steps]);
}
