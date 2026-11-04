import { JourneyCharacter } from './BrandJourney';
import LifestyleFilm, { type LifestyleClip } from './LifestyleFilm';
import type { useAmbientMotion } from './useAmbientMotion';
import { useStoryScroll } from './useStoryScroll';
import styles from './ScrollStory.module.css';

const stories = [
  {
    clip: 'salad',
    id: 'meal',
    title: ['한 끼도,', '한 장으로.'],
    text: '찍고, 확인하고, 기록해요.',
    pose: 'camera',
    alt: '초록 테이블 위 삶은 달걀과 채소 샐러드',
    poseAlt: '카메라를 든 꾸기',
  },
  {
    clip: 'trail',
    id: 'running',
    title: ['오늘도,', '내 페이스로.'],
    text: '오늘의 움직임을 기록해요.',
    pose: 'hiking',
    alt: '해안에서 자기 페이스로 함께 달리는 두 사람',
    poseAlt: '배낭을 메고 걷는 꾸기',
  },
  {
    clip: 'deadlift',
    id: 'weight',
    title: ['한 세트씩,', '더 단단하게.'],
    text: '루틴부터 세트까지, 가볍게 기록해요.',
    pose: 'heart',
    alt: '창가 헬스장에서 바벨을 들어 올리는 사람',
    poseAlt: '하트를 안고 힘을 보태는 꾸기',
  },
] as const;
const extraClips: LifestyleClip[] = ['hummus', 'running', 'bench', 'rest', 'squat', 'gym'];

export default function DailyStory({ motion }: { motion: ReturnType<typeof useAmbientMotion> }) {
  const staticScene = motion.reduced || motion.paused;
  const { sceneRef, stageRef, activeMask } = useStoryScroll(staticScene);
  return (
    <section
      id="features"
      ref={sceneRef}
      className={styles.storyTrack}
      data-static={staticScene}
      aria-label="꾸기의 하루와 기록"
    >
      <span id="about" className={styles.aboutAnchor} aria-hidden="true" />
      <div ref={stageRef} className={styles.storyStage}>
        {stories.map((story, i) => (
          <article
            key={story.id}
            className={styles.story}
            aria-labelledby={`${story.id}-title`}
            data-scene={i}
          >
            <div data-story-card={i} className={styles.card} role="img" aria-label={story.alt}>
              <LifestyleFilm
                clip={story.clip}
                moving={motion.moving && Boolean(activeMask & (1 << i))}
              />
            </div>
            <div className={styles.storyCopy}>
              <span className={styles.sceneNumber} aria-hidden="true">
                0{i + 1} / 03
              </span>
              <div className={styles.copyHeading}>
                <h2 id={`${story.id}-title`}>
                  {story.title[0]}
                  <br />
                  {story.title[1]}
                </h2>
                <div className={styles.copyCharacter}>
                  <JourneyCharacter
                    pose={story.pose}
                    moving={motion.moving && Boolean(activeMask & (1 << (i + 12)))}
                    alt={story.poseAlt}
                  />
                </div>
              </div>
              <p>{story.text}</p>
            </div>
          </article>
        ))}
        <div className={styles.extraCards} aria-hidden="true">
          {extraClips.map((clip, i) => (
            <div key={clip} data-story-card={i + 3} className={styles.card}>
              <LifestyleFilm
                clip={clip}
                moving={motion.moving && Boolean(activeMask & (1 << (i + 3)))}
              />
            </div>
          ))}
        </div>
        <div className={styles.wallShade} aria-hidden="true" />
        <div className={styles.collectionTitle}>
          <h2 aria-label="꾸준히기록">
            <span className={styles.wordmark} aria-hidden="true">
              <span>꾸</span>
              <span className={styles.wordMiddle}>준히</span>
              <span>기</span>
              <span className={styles.wordEnd}>록</span>
            </span>
          </h2>
        </div>
      </div>
    </section>
  );
}
