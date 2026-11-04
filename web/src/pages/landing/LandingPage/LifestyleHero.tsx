import { useState } from 'react';
import { useAmbientMotion } from './useAmbientMotion';
import { useHouseScrub } from './useHouseScrub';
import styles from './ScrollStory.module.css';

export default function LifestyleHero({
  motion,
}: {
  motion?: ReturnType<typeof useAmbientMotion>;
}) {
  const ownMotion = useAmbientMotion();
  const { moving, reduced, paused, setPaused } = motion ?? ownMotion;
  const [failed, setFailed] = useState(false);
  const { sceneRef, stageRef, videoRef } = useHouseScrub(moving && !failed);
  const poster =
    reduced || paused || failed ? '/kkugi-house/open.webp' : '/kkugi-house/closed.webp';
  return (
    <section
      id="intro"
      ref={sceneRef}
      className={styles.intro}
      data-static={reduced || paused}
      data-moving={moving}
      data-reduced={reduced}
      aria-labelledby="landing-title"
    >
      <h1 id="landing-title" className={styles.srOnly}>
        꾸기
      </h1>
      <div ref={stageRef} className={styles.introStage}>
        <div className={styles.houseFilm} role="img" aria-label="문을 열고 등장하는 꾸기">
          <img src={poster} alt="" width={1600} height={900} fetchPriority="high" />
          <video
            ref={videoRef}
            muted
            playsInline
            preload="none"
            hidden
            aria-hidden="true"
            onError={() => setFailed(true)}
            width={1280}
            height={720}
          />
        </div>
        <div className={styles.introControls}>
          <a href="#features" aria-label="꾸기의 하루 보기">
            <span aria-hidden="true">↓</span>
          </a>
          <button
            type="button"
            disabled={reduced}
            aria-pressed={paused || reduced}
            aria-label={
              reduced ? '움직임 줄이기 적용 중' : paused ? '움직임 재생' : '움직임 멈추기'
            }
            onClick={() => setPaused(!paused)}
          >
            <span aria-hidden="true">{paused || reduced ? '▷' : 'Ⅱ'}</span>
          </button>
        </div>
      </div>
    </section>
  );
}
