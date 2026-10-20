/*
 * 공개 랜딩. 로그인 앞에서 꾸기를 소개하고 앱 내려받기로 이끈다. 대시보드 6화면(ADR-10)에 세지 않는다.
 *
 * 스크롤에 따라 장면이 진행된다. 인사말과 발자국 달력(StampScene), 소개 문장, 뻐꾸기 시계(CuckooClock),
 * 기능 네 가지(FeatureScene), 발자국이 꾸기에게 이어지는 내려받기 띠 순서다. 고정 장면의 진행률은 useScrollProgress가 계산한다.
 * 서버를 호출하지 않는다.
 */
import { APK_DOWNLOAD_URL, poseSrc, TEAM_BLOG_URL } from './content';
import CuckooClock from './CuckooClock';
import FeatureScene from './FeatureScene';
import KkugiPose from './KkugiPose';
import styles from './LandingPage.module.css';
import StampScene, { Footprint } from './StampScene';

export default function LandingPage() {
  return (
    <div className={styles.page}>
      <header className={styles.header}>
        <a className={styles.brand} href="#intro">
          <img src={poseSrc('wave')} alt="" width={457} height={480} />
          꾸기
        </a>
        <nav aria-label="랜딩 메뉴">
          <ul className={styles.nav}>
            <li>
              <a href="#about">소개</a>
            </li>
            <li>
              <a href="#features">기능</a>
            </li>
            <li>
              <a className={styles.headerButton} href="#download">
                앱 내려받기
              </a>
            </li>
          </ul>
        </nav>
      </header>

      <main>
        <StampScene />

        <section id="about" className={styles.about} aria-labelledby="landing-about">
          <h2 id="landing-about" className={styles.aboutTitle}>
            소개할게요!
            <br />
            꾸준히 기록하는 친구, 꾸기
          </h2>
          <p className={styles.sceneDescription}>
            먹은 것을 하나하나 적고 운동을 따로 정리하다 보면 기록은 금방 멈춰요.
            <br />
            꾸기는 기록하는 손을 덜고, 기록할 때를 챙겨 줘요.
          </p>
        </section>

        <CuckooClock />

        <FeatureScene />

        <section id="download" className={styles.download} aria-labelledby="landing-download">
          <div className={styles.trail} aria-hidden="true">
            {Array.from({ length: 7 }, (_, index) => (
              <Footprint key={index} className={styles.trailStep} />
            ))}
          </div>
          <div className={styles.downloadCopy}>
            <h2 id="landing-download" className={styles.downloadTitle}>
              오늘부터 한 칸씩,
              <br />
              꾸기와 함께해요
            </h2>
            <p className={styles.downloadDescription}>Android 앱으로 만날 수 있어요.</p>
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
              <a
                className={styles.secondaryButton}
                href={TEAM_BLOG_URL}
                target="_blank"
                rel="noopener noreferrer"
              >
                팀 블로그
              </a>
            </div>
          </div>
          <KkugiPose
            className={styles.downloadKkugi}
            pose="phone"
            alt="휴대폰을 보며 웃는 꾸기"
            width={480}
            height={472}
          />
        </section>
      </main>

      <footer className={styles.footer}>
        <p>© 2026 꾸기 팀</p>
      </footer>
    </div>
  );
}
