import { APK_DOWNLOAD_URL, poseSrc, TEAM_BLOG_URL } from './content';
import LifestyleHero from './LifestyleHero';
import LifestyleFilm from './LifestyleFilm';
import { JourneyCharacter, DayScene, NotificationScene, ReportScene } from './BrandJourney';
import { useAmbientMotion } from './useAmbientMotion';
import styles from './Lifestyle.module.css';

/** 공개 랜딩. 일상의 장면에서 시작해 폰 앱의 식사·운동 기록과 꾸준함을 소개한다. */
export default function LandingPage() {
  const motion = useAmbientMotion();
  return (
    <div className={styles.page}>
      <a className={styles.skipLink} href="#about">
        본문으로 바로 가기
      </a>
      <main>
        <LifestyleHero motion={motion} />
        <header className={styles.header}>
          <a className={styles.brand} href="#intro">
            <img src={poseSrc('wave')} alt="" width={457} height={480} />
            꾸기
          </a>
          <nav aria-label="랜딩 메뉴">
            <ul>
              <li>
                <a href="#about">소개</a>
              </li>
              <li>
                <a href="#features">기능</a>
              </li>
              <li>
                <a className={styles.headerButton} href="#download">
                  앱 내려받기 <span aria-hidden="true">↗</span>
                </a>
              </li>
            </ul>
          </nav>
          <button
            className={styles.pageMotion}
            type="button"
            disabled={motion.reduced}
            aria-pressed={motion.paused || motion.reduced}
            onClick={() => motion.setPaused(!motion.paused)}
          >
            {motion.reduced
              ? '움직임 줄이기 적용 중'
              : motion.paused
                ? '움직임 재생'
                : '움직임 멈추기'}
          </button>
        </header>

        <section id="about" className={styles.about} aria-labelledby="landing-about">
          <h2 id="landing-about">
            잘 먹고,
            <br />
            나답게 움직이고.
          </h2>

          <JourneyCharacter pose="wave" moving={motion.moving} alt="날개를 흔들어 인사하는 꾸기" />
        </section>
        <section id="features" className={styles.features} aria-label="꾸기의 기능">
          <article className={styles.story} aria-labelledby="meal-title">
            <div className={styles.storyImage}>
              <div role="img" aria-label="초록 테이블 위 삶은 달걀과 채소 샐러드">
                <LifestyleFilm clip="salad" moving={motion.moving} />
              </div>
            </div>
            <div className={styles.storyCopy}>
              <div className={styles.storyHeading}>
                <h2 id="meal-title">
                  한 끼도,
                  <br />한 장으로.
                </h2>
                <div className={styles.storyCharacter}>
                  <JourneyCharacter pose="camera" moving={motion.moving} alt="카메라를 든 꾸기" />
                </div>
              </div>
              <p>찍고, 확인하고, 기록해요.</p>
            </div>
          </article>
          <article
            className={`${styles.story} ${styles.reverseStory}`}
            aria-labelledby="running-title"
          >
            <div className={styles.storyImage}>
              <div role="img" aria-label="해안에서 자기 페이스로 함께 달리는 두 사람">
                <LifestyleFilm clip="trail" moving={motion.moving} />
              </div>
            </div>
            <div className={styles.storyCopy}>
              <div className={styles.storyHeading}>
                <h2 id="running-title">
                  오늘도,
                  <br />내 페이스로.
                </h2>
                <div className={styles.storyCharacter}>
                  <JourneyCharacter
                    pose="hiking"
                    moving={motion.moving}
                    alt="배낭을 메고 걷는 꾸기"
                  />
                </div>
              </div>
              <p>오늘의 움직임을 기록해요.</p>
            </div>
          </article>
          <article className={styles.story} aria-labelledby="weight-title">
            <div className={styles.storyImage}>
              <div role="img" aria-label="창가 헬스장에서 바벨을 들어 올리는 사람">
                <LifestyleFilm clip="deadlift" moving={motion.moving} />
              </div>
            </div>
            <div className={styles.storyCopy}>
              <div className={styles.storyHeading}>
                <h2 id="weight-title">
                  한 세트씩,
                  <br />더 단단하게.
                </h2>
                <div className={styles.storyCharacter}>
                  <JourneyCharacter
                    pose="heart"
                    moving={motion.moving}
                    alt="하트를 안고 힘을 보태는 꾸기"
                  />
                </div>
              </div>
              <p>루틴부터 세트까지, 가볍게 기록해요.</p>
            </div>
          </article>
        </section>
        <DayScene motion={motion} />
        <NotificationScene motion={motion} />
        <ReportScene motion={motion} />
        <section id="download" className={styles.download} aria-labelledby="landing-download">
          <JourneyCharacter pose="heart" moving={motion.moving} alt="하트를 안고 응원하는 꾸기" />
          <h2 id="landing-download">
            오늘부터,
            <br />
            꾸준히.
          </h2>

          <div className={styles.actions}>
            {APK_DOWNLOAD_URL ? (
              <a className={styles.primaryButton} href={APK_DOWNLOAD_URL}>
                Android 앱 내려받기
              </a>
            ) : (
              <button className={styles.primaryButton} type="button" disabled>
                곧 공개돼요
              </button>
            )}
            <a href={TEAM_BLOG_URL} target="_blank" rel="noopener noreferrer">
              팀 블로그 <span aria-hidden="true">↗</span>
            </a>
          </div>
          <span className={styles.platform}>Android</span>
        </section>
      </main>
      <footer className={styles.footer}>
        <span>© 2026 꾸기 팀</span>
      </footer>
    </div>
  );
}
