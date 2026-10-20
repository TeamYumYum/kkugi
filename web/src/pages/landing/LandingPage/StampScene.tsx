/*
 * 첫 장면. 화면을 채우는 인사말 뒤로 한 달 달력이 깔리고(진행률 0.05~0.2), 스크롤하는 만큼 하루 한 칸씩
 * 꾸기 발자국 도장이 찍힌다(0.15~0.7). 다 찍히면 달력이 물러나고 꾸기와 이름이 나타난다(0.74~0.94).
 * "꾸준히 기록하다"와 "뻐꾸기"를 함께 보여 주는 연출이다. 달력은 장식이라 읽히지 않는다.
 */
import { useRef, type CSSProperties } from 'react';
import { STAMP_DAYS, STAMP_WEEKDAYS } from './content';
import KkugiPose from './KkugiPose';
import styles from './LandingPage.module.css';
import { useScrollProgress } from './useScrollProgress';

const TONES = ['orange', 'green', 'carrot'] as const;

/** 날마다 조금씩 다른 도장 각도. 같은 화면에서는 늘 같은 값이다 */
function stampAngle(day: number) {
  return ((day * 37) % 50) - 25;
}

export function Footprint({ className }: { className?: string }) {
  return (
    <svg className={className} viewBox="0 0 40 40" focusable="false" aria-hidden="true">
      <path d="M20 36 V21 M20 21 L9 7 M20 21 L31 7 M20 21 V4" />
    </svg>
  );
}

export default function StampScene() {
  const trackRef = useRef<HTMLElement>(null);
  useScrollProgress(trackRef);

  return (
    <section
      ref={trackRef}
      id="intro"
      className={styles.stampTrack}
      aria-labelledby="landing-title"
    >
      <div className={styles.stampStage}>
        <div className={styles.calendar} aria-hidden="true">
          {STAMP_WEEKDAYS.map((weekday) => (
            <span key={weekday} className={styles.weekday}>
              {weekday}
            </span>
          ))}
          {Array.from({ length: STAMP_DAYS }, (_, index) => (
            <span
              key={index}
              className={styles.day}
              style={
                {
                  '--start': (0.15 + (index / STAMP_DAYS) * 0.55).toFixed(3),
                  '--angle': `${stampAngle(index)}deg`,
                } as CSSProperties
              }
            >
              <span className={styles.dayNumber}>{index + 1}</span>
              <Footprint className={`${styles.stamp} ${styles[`stamp-${TONES[index % 3]}`]}`} />
            </span>
          ))}
        </div>
        <h1 id="landing-title" className={styles.giantTitle}>
          뻐꾹! 꾸기예요
        </h1>
        <div className={styles.stampEnd}>
          <KkugiPose
            lazy={false}
            className={styles.stampKkugi}
            pose="wave"
            alt="꾸기"
            width={457}
            height={480}
          />
          <p className={styles.wordmark}>꾸기</p>
          <p className={styles.stampCaption}>매일 한 칸씩, 꾸준히</p>
        </div>
        <p className={styles.scrollHint} aria-hidden="true">
          아래로 내려 보세요
          <span className={styles.chevron} />
        </p>
      </div>
    </section>
  );
}
