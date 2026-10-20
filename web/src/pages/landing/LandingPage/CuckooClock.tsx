/*
 * 뻐꾸기 시계 장면. 스크롤하면 문이 열리고(진행률 0.1~0.35) 꾸기가 튀어나오고(0.35~0.6) "뻐꾹!" 하고 운다(0.6~0.75).
 * 진자는 스크롤과 상관없이 천천히 흔들린다. 시계는 장식이라 읽히지 않고, 꾸기 그림만 대체 텍스트를 가진다.
 * 튀어나온 꾸기는 인사하는 반복 애니메이션이다(KkugiPose).
 */
import { useRef } from 'react';
import KkugiPose from './KkugiPose';
import styles from './LandingPage.module.css';
import { useScrollProgress } from './useScrollProgress';

export default function CuckooClock() {
  const trackRef = useRef<HTMLElement>(null);
  useScrollProgress(trackRef);

  return (
    <section ref={trackRef} className={styles.clockTrack} aria-labelledby="landing-clock">
      <div className={styles.clockStage}>
        <div className={styles.clockCopy}>
          <p className={styles.eyebrow}>꾸기가 하는 일</p>
          <h2 id="landing-clock" className={styles.sceneTitle}>
            때가 되면, 뻐꾹!
          </h2>
          <p className={styles.sceneDescription}>
            뻐꾸기시계처럼 기록할 때를 알려 줘요. 끼니마다, 운동하는 날마다 꾸기가 먼저 찾아와요.
          </p>
        </div>
        <div className={styles.clock}>
          <svg
            className={styles.clockArt}
            viewBox="0 0 200 330"
            aria-hidden="true"
            focusable="false"
          >
            <g className={styles.pendulum}>
              <line x1="100" y1="240" x2="100" y2="300" strokeWidth="3" />
              <circle cx="100" cy="304" r="13" />
            </g>
            <g className={styles.weights}>
              <line x1="62" y1="240" x2="62" y2="282" strokeWidth="2" />
              <line x1="138" y1="240" x2="138" y2="268" strokeWidth="2" />
              <ellipse cx="62" cy="294" rx="8" ry="13" />
              <ellipse cx="138" cy="280" rx="8" ry="13" />
            </g>
            <rect className={styles.clockBody} x="22" y="78" width="156" height="170" rx="14" />
            <polygon className={styles.clockRoof} points="4,92 100,10 196,92" />
            <circle className={styles.clockRoofDot} cx="100" cy="30" r="6" />
            <rect className={styles.doorHole} x="74" y="92" width="52" height="48" rx="6" />
            <rect className={styles.doorLeft} x="74" y="92" width="26" height="48" rx="3" />
            <rect className={styles.doorRight} x="100" y="92" width="26" height="48" rx="3" />
            <rect className={styles.perch} x="66" y="140" width="68" height="6" rx="3" />
            <circle className={styles.clockFace} cx="100" cy="196" r="38" />
            <g className={styles.clockTicks}>
              <line x1="100" y1="164" x2="100" y2="171" />
              <line x1="132" y1="196" x2="125" y2="196" />
              <line x1="100" y1="228" x2="100" y2="221" />
              <line x1="68" y1="196" x2="75" y2="196" />
            </g>
            <g className={styles.clockHands}>
              <line x1="100" y1="196" x2="100" y2="174" strokeWidth="4" />
              <line x1="100" y1="196" x2="116" y2="205" strokeWidth="3" />
              <circle cx="100" cy="196" r="4" />
            </g>
          </svg>
          <KkugiPose
            className={styles.clockKkugi}
            pose="wave"
            alt="시계에서 나온 꾸기"
            width={457}
            height={480}
          />
          <span className={styles.bubble} aria-hidden="true">
            뻐꾹!
          </span>
        </div>
      </div>
    </section>
  );
}
