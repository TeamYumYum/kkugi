import LifestyleFilm, { type LifestyleClip } from './LifestyleFilm';
import { useAmbientMotion } from './useAmbientMotion';
import { useHeroScroll } from './useHeroScroll';
import styles from './Lifestyle.module.css';

const lanes: LifestyleClip[][] = [
  ['hummus', 'squat', 'running'],
  ['salad', 'gym', 'rest'],
  ['deadlift', 'bench', 'trail'],
];

export default function LifestyleHero({
  motion,
}: {
  motion?: ReturnType<typeof useAmbientMotion>;
}) {
  const ownMotion = useAmbientMotion();
  const { moving, reduced, paused, setPaused } = motion ?? ownMotion;
  const { sceneRef, stageRef } = useHeroScroll(reduced || paused);
  return (
    <section
      id="intro"
      ref={sceneRef}
      className={styles.hero}
      aria-labelledby="landing-title"
      data-moving={moving}
      data-reduced={reduced}
    >
      <div ref={stageRef} className={styles.heroStage}>
        <div className={styles.collage} aria-hidden="true">
          {lanes.map((clips, lane) => (
            <div
              key={lane}
              className={`${styles.lane} ${lane === 1 ? styles.middleLane : lane === 2 ? styles.lowerLane : ''}`}
            >
              <div className={styles.track}>
                {[0, 1].map((copy) => (
                  <div key={copy} className={styles.group}>
                    {clips.map((clip) => (
                      <LifestyleFilm key={clip} clip={clip} moving={moving} />
                    ))}
                  </div>
                ))}
              </div>
            </div>
          ))}
        </div>
        <div className={styles.heroCopy}>
          <h1 id="landing-title" aria-label="꾸준히 기록하다">
            <span className={styles.wordmark} aria-hidden="true">
              <span>꾸</span>
              <span className={styles.wordMiddle}>준히 </span>
              <span>기</span>
              <span className={styles.wordEnd}>록하다</span>
            </span>
          </h1>
        </div>
        <div className={styles.heroBottom}>
          <a href="#about" aria-label="꾸기의 하루 보기" title="꾸기의 하루 보기">
            <span aria-hidden="true">↓</span>
          </a>
          <button
            type="button"
            disabled={reduced}
            aria-pressed={paused || reduced}
            aria-label={
              reduced ? '움직임 줄이기 적용 중' : paused ? '움직임 재생' : '움직임 멈추기'
            }
            title={reduced ? '움직임 줄이기 적용 중' : paused ? '움직임 재생' : '움직임 멈추기'}
            onClick={() => setPaused(!paused)}
          >
            <span aria-hidden="true">{paused || reduced ? '▷' : 'Ⅱ'}</span>
          </button>
        </div>
      </div>
    </section>
  );
}
