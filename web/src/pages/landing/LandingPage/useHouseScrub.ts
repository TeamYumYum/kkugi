import { useEffect, useRef } from 'react';

const clamp = (value: number) => Math.max(0, Math.min(1, value));

/** Keep the video paused. One seek at a time follows the latest native scroll position. */
export function useHouseScrub(enabled: boolean) {
  const sceneRef = useRef<HTMLElement>(null);
  const stageRef = useRef<HTMLDivElement>(null);
  const videoRef = useRef<HTMLVideoElement>(null);

  useEffect(() => {
    const scene = sceneRef.current;
    const stage = stageRef.current;
    const video = videoRef.current;
    if (!scene || !stage || !video || !enabled) return;
    let active = true;
    let inView = false;
    let ready = false;
    let desired = 0;
    let frame = 0;
    const seek = () => {
      if (!active || !inView || !ready || video.seeking || !Number.isFinite(video.duration)) return;
      const end = Math.max(0, video.duration - 1 / 30);
      const target = desired * end;
      if (Math.abs(video.currentTime - target) > 1 / 30) {
        try {
          video.currentTime = target;
        } catch {
          // A later loadeddata/seeked event retries after the media becomes seekable.
        }
      } else {
        video.hidden = false;
      }
    };
    const update = () => {
      frame = 0;
      const distance = scene.offsetHeight - stage.offsetHeight;
      const progress = distance > 0 ? clamp(-scene.getBoundingClientRect().top / distance) : 1;
      scene.style.setProperty('--progress', String(progress));
      // Leave a short closed-door opening and a still greeting at the end.
      desired = clamp((progress - 0.03) / 0.85);
      seek();
    };
    const schedule = () => {
      if (!frame) frame = requestAnimationFrame(update);
    };
    const loaded = () => {
      ready = true;
      schedule();
    };
    const seeked = () => {
      if (active && inView) video.hidden = false;
      schedule();
    };
    const enter = () => {
      inView = true;
      if (!video.getAttribute('src')) {
        video.src = '/kkugi-house/reveal.mp4';
        video.load();
      }
      schedule();
    };
    const leave = () => {
      inView = false;
      video.hidden = true;
    };
    video.addEventListener('loadeddata', loaded);
    video.addEventListener('seeked', seeked);
    const intersection =
      typeof IntersectionObserver === 'undefined'
        ? null
        : new IntersectionObserver(([entry]) => (entry.isIntersecting ? enter() : leave()), {
            rootMargin: '200px 0px',
          });
    if (intersection) intersection.observe(stage);
    else enter();
    window.addEventListener('scroll', schedule, { passive: true });
    window.addEventListener('resize', schedule);
    const resize = typeof ResizeObserver === 'undefined' ? null : new ResizeObserver(schedule);
    resize?.observe(scene);
    resize?.observe(stage);
    schedule();
    return () => {
      active = false;
      cancelAnimationFrame(frame);
      intersection?.disconnect();
      resize?.disconnect();
      window.removeEventListener('scroll', schedule);
      window.removeEventListener('resize', schedule);
      video.removeEventListener('loadeddata', loaded);
      video.removeEventListener('seeked', seeked);
      video.hidden = true;
      video.pause();
      video.removeAttribute('src');
      video.load();
    };
  }, [enabled]);
  return { sceneRef, stageRef, videoRef };
}
