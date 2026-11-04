import { useEffect, useRef } from 'react';
import styles from './Lifestyle.module.css';

export type LifestyleClip =
  | 'hummus'
  | 'salad'
  | 'running'
  | 'gym'
  | 'trail'
  | 'rest'
  | 'bench'
  | 'squat'
  | 'deadlift'
  | 'day-meal'
  | 'day-recovery'
  | 'day-stretch';

/** 포스터는 항상 남는다. 화면 밖·정지·재생 실패 상태에서는 영상이 이를 가리지 않는다. */
export default function LifestyleFilm({ clip, moving }: { clip: LifestyleClip; moving: boolean }) {
  const frameRef = useRef<HTMLDivElement>(null);
  const videoRef = useRef<HTMLVideoElement>(null);
  const failed = useRef(false);
  const asset = clip === 'trail' || clip === 'deadlift' ? `${clip}-hd` : clip;
  const poster = `/lifestyle/${asset}.webp`;

  useEffect(() => {
    const video = videoRef.current;
    const frame = frameRef.current;
    if (!video || !frame || !moving || failed.current) return;
    let active = true;
    let inView = false;
    let playAttempt = 0;
    const show = () => {
      if (active && inView) video.hidden = false;
    };
    const fail = () => {
      failed.current = true;
      video.hidden = true;
      video.pause();
    };
    const stop = () => {
      playAttempt += 1;
      inView = false;
      video.pause();
      video.hidden = true;
    };
    const start = () => {
      inView = true;
      if (failed.current) return;
      const attempt = ++playAttempt;
      if (!video.getAttribute('src')) video.src = `/lifestyle/${asset}.mp4`;
      try {
        void video.play()?.catch(() => {
          if (active && inView && attempt === playAttempt) fail();
        });
      } catch {
        fail();
      }
    };
    video.addEventListener('playing', show);
    video.addEventListener('error', fail);
    const observer =
      typeof IntersectionObserver === 'undefined'
        ? null
        : new IntersectionObserver(
            ([entry]) => {
              if (entry.isIntersecting) start();
              else stop();
            },
            { threshold: 0.05 },
          );
    if (observer) observer.observe(frame);
    else start();
    return () => {
      active = false;
      observer?.disconnect();
      video.removeEventListener('playing', show);
      video.removeEventListener('error', fail);
      stop();
      video.removeAttribute('src');
      video.load();
    };
  }, [asset, moving]);

  return (
    <div ref={frameRef} className={`${styles.film} ${styles[clip] ?? ''}`}>
      <img src={poster} alt="" width={640} height={640} />
      <video
        ref={videoRef}
        poster={poster}
        muted
        playsInline
        loop
        preload="none"
        hidden
        aria-hidden="true"
      />
    </div>
  );
}
