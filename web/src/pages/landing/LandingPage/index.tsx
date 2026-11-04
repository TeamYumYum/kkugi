import { APK_DOWNLOAD_URL, poseSrc, TEAM_BLOG_URL } from './content';
import LifestyleHero from './LifestyleHero';
import DailyStory from './DailyStory';
import { JourneyCharacter, DayScene, NotificationScene, ReportScene } from './BrandJourney';
import { useAmbientMotion } from './useAmbientMotion';
import styles from './Lifestyle.module.css';

/** 공개 랜딩. 일상의 장면에서 시작해 폰 앱의 식사·운동 기록과 꾸준함을 소개한다. */
export default function LandingPage() {
  const motion = useAmbientMotion();
  return (
    <div className={styles.page}>
      <a className={styles.skipLink} href="#features">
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

        <DailyStory motion={motion} />
        <NotificationScene motion={motion} />
        <ReportScene motion={motion} />
        <DayScene motion={motion} />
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
