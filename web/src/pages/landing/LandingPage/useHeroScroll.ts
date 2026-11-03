import { useEffect, useRef } from 'react';

const clamp = (value: number) => Math.min(1, Math.max(0, value));
const ease = (value: number) => value * value * (3 - 2 * value);

/** 스크롤을 가로채지 않고, 고정 장면의 진행률만 CSS에 전달한다. */
export function useHeroScroll(staticScene: boolean) {
  const sceneRef = useRef<HTMLElement>(null);
  const stageRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const scene = sceneRef.current;
    const stage = stageRef.current;
    if (!scene || !stage) return;
    let frame = 0;
    const update = () => {
      frame = 0;
      const distance = scene.offsetHeight - stage.offsetHeight;
      const top = scene.getBoundingClientRect().top;
      const progress =
        distance > 0
          ? clamp(-top / distance)
          : clamp((window.innerHeight - top) / (window.innerHeight * 0.8));
      const spread = staticScene ? 1 : ease(clamp((progress - 0.03) / 0.52));
      const reveal = staticScene ? 1 : ease(clamp((progress - 0.3) / 0.25));
      scene.style.setProperty('--spread', String(spread));
      scene.style.setProperty('--reveal', String(reveal));
      scene.style.setProperty(
        '--word',
        String(staticScene ? 1 : ease(clamp((progress - 0.58) / 0.27))),
      );
      scene.style.setProperty('--middle-opacity', String(1 - clamp(spread * 2.5)));
    };
    const schedule = () => {
      if (!frame) frame = requestAnimationFrame(update);
    };
    update();
    window.addEventListener('scroll', schedule, { passive: true });
    window.addEventListener('resize', schedule);
    const observer = typeof ResizeObserver === 'undefined' ? null : new ResizeObserver(schedule);
    observer?.observe(scene);
    observer?.observe(stage);
    return () => {
      cancelAnimationFrame(frame);
      observer?.disconnect();
      window.removeEventListener('scroll', schedule);
      window.removeEventListener('resize', schedule);
    };
  }, [staticScene]);

  return { sceneRef, stageRef };
}
