import { useEffect, useRef } from 'react';

/** 시간 대신 스크롤 위치로 알림을 쌓는다. 정적 모드에서는 모두 표시한다. */
export function useNotificationSequence(staticScene: boolean) {
  const sceneRef = useRef<HTMLElement>(null);
  const stageRef = useRef<HTMLDivElement>(null);
  const stackRef = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const scene = sceneRef.current;
    const stage = stageRef.current;
    const stack = stackRef.current;
    if (!scene || !stage || !stack) return;
    let frame = 0;
    const update = () => {
      frame = 0;
      const distance = scene.offsetHeight - stage.offsetHeight;
      const top = scene.getBoundingClientRect().top;
      // 낮은 화면에서는 고정하지 않고 장면이 화면을 지나는 동안 누적한다.
      const progress =
        distance > 0
          ? -top / distance
          : (window.innerHeight * 0.7 - top) / Math.max(stage.offsetHeight * 0.7, 1);
      const count = staticScene ? 3 : [0.08, 0.38, 0.68].filter((step) => progress >= step).length;
      stack.dataset.count = String(count);
      stack.style.setProperty('--count', String(count));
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
  return { sceneRef, stageRef, stackRef };
}
