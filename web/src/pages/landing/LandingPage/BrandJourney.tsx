import { useNotificationSequence } from './useNotificationSequence';
import { poseSrc } from './content';
import KkugiPose from './KkugiPose';
import LifestyleFilm from './LifestyleFilm';
import { useHeroScroll } from './useHeroScroll';
import type { useAmbientMotion } from './useAmbientMotion';
import styles from './Lifestyle.module.css';

type Motion = ReturnType<typeof useAmbientMotion>;

export function JourneyCharacter({
  pose,
  moving,
  alt = '꾸기',
}: {
  pose: string;
  moving: boolean;
  alt?: string;
}) {
  return (
    <div className={styles.character}>
      {moving ? (
        <KkugiPose pose={pose} alt={alt} width={480} height={480} />
      ) : (
        <img src={poseSrc(pose)} alt={alt} width={480} height={480} />
      )}
    </div>
  );
}

/** 첨부 영상에서 추린 하루의 세 장면으로 기능 소개와 알림을 연결한다. */
export function DayScene({ motion }: { motion: Motion }) {
  const { sceneRef, stageRef } = useHeroScroll(motion.reduced || motion.paused);
  return (
    <section id="kkugi-day" ref={sceneRef} className={styles.dayScene} aria-labelledby="day-title">
      <div ref={stageRef}>
        <h2 id="day-title">하루 곳곳에, 꾸기.</h2>
        <div className={styles.dayFilms}>
          <div role="img" aria-label="식사하는 사람들 곁을 지나는 꾸기">
            <LifestyleFilm clip="day-meal" moving={motion.moving} />
          </div>
          <div role="img" aria-label="운동 후 쉬는 사람 곁을 지나는 꾸기">
            <LifestyleFilm clip="day-recovery" moving={motion.moving} />
          </div>
          <div role="img" aria-label="저녁에 스트레칭하는 사람들과 꾸기">
            <LifestyleFilm clip="day-stretch" moving={motion.moving} />
          </div>
        </div>
      </div>
    </section>
  );
}

const notifications = [
  { type: '운동', text: '운동할 시간이에요', pose: 'hiking' },
  { type: '식단 기록', text: '오늘의 식사를 기록해요', pose: 'camera' },
  { type: '리포트', text: '주간 리포트가 도착했어요', pose: 'laptop' },
];

export function NotificationScene({ motion }: { motion: Motion }) {
  const { sceneRef, stageRef, stackRef } = useNotificationSequence(motion.reduced || motion.paused);
  return (
    <section
      ref={sceneRef}
      className={`${styles.journeyTrack} ${styles.notificationScene}`}
      data-reduced={motion.reduced}
      data-moving={motion.moving}
      aria-labelledby="notification-title"
    >
      <div ref={stageRef} className={styles.journeyStage}>
        <div className={styles.journeyCopy}>
          <h2 id="notification-title">
            기록할 때,
            <br />
            꾸기가 톡.
          </h2>
        </div>
        <div className={styles.notificationArt}>
          <JourneyCharacter pose="phone" moving={motion.moving} alt="휴대폰을 보며 웃는 꾸기" />
          <div
            ref={stackRef}
            className={styles.notificationStack}
            role="group"
            aria-label="알림 예시"
            data-count="0"
          >
            {notifications.map(({ type, text, pose }, index) => (
              <div key={type} className={styles.notificationCard} data-order={index + 1}>
                <img src={poseSrc(pose)} alt="" width={48} height={48} />
                <div>
                  <div className={styles.notificationMeta}>
                    <span>꾸기 · {type}</span>
                    <span>지금</span>
                  </div>
                  <strong>{text}</strong>
                </div>
              </div>
            ))}
          </div>
          <span className={styles.exampleCaption}>알림 예시</span>
        </div>
      </div>
    </section>
  );
}

const week = [
  { day: '월', kcal: 1980, workout: true },
  { day: '화', kcal: 2050, workout: false },
  { day: '수', kcal: 2240, workout: true },
  { day: '목', kcal: 1890, workout: false },
  { day: '금', kcal: 2010, workout: true },
  { day: '토', kcal: 2380, workout: false },
  { day: '일', kcal: 1950, workout: false },
];

export function ReportScene({ motion }: { motion: Motion }) {
  const { sceneRef, stageRef } = useHeroScroll(motion.reduced || motion.paused);
  return (
    <section
      id="weekly-report"
      ref={sceneRef}
      className={`${styles.journeyTrack} ${styles.reportScene}`}
      data-reduced={motion.reduced}
      aria-labelledby="report-title"
    >
      <div ref={stageRef} className={styles.journeyStage}>
        <div className={styles.journeyCopy}>
          <h2 id="report-title">
            쌓인 기록을,
            <br />
            한눈에.
          </h2>
          <JourneyCharacter
            pose="laptop"
            moving={motion.moving}
            alt="노트북으로 기록을 살펴보는 꾸기"
          />
        </div>
        <div className={styles.reportCards}>
          <figure className={styles.intakeCard}>
            <figcaption>
              <span>하루 섭취</span>
              <span>월 — 일</span>
            </figcaption>
            <p className={styles.reportNumber}>
              2,071 <small>kcal / 하루 평균</small>
            </p>
            <svg
              viewBox="0 0 350 205"
              role="img"
              aria-label="하루 섭취 예시. 월 1980, 화 2050, 수 2240, 목 1890, 금 2010, 토 2380, 일 1950 킬로칼로리. 목표 2100 킬로칼로리."
            >
              <line x1="8" x2="342" y1="54" y2="54" stroke="#868e96" strokeDasharray="4 4" />
              <text x="342" y="36" textAnchor="end" className={styles.chartGoal}>
                목표 2,100
              </text>
              {week.map(({ day, kcal }, i) => (
                <g key={day}>
                  <rect
                    className={styles.chartBar}
                    x={16 + i * 47}
                    y={180 - kcal * 0.06}
                    width="30"
                    height={kcal * 0.06}
                    rx="6"
                    fill={Math.abs(kcal - 2100) > 210 ? '#ff8fab' : '#7db9f5'}
                  />
                  <text x={31 + i * 47} y="201" textAnchor="middle" className={styles.chartDay}>
                    {day}
                  </text>
                </g>
              ))}
            </svg>
            <div className={styles.chartLegend}>
              <span>
                <i />
                목표 범위 안 · ±10%
              </span>
              <span>
                <i />
                목표 범위 밖
              </span>
            </div>
          </figure>
          <figure className={styles.workoutCard}>
            <figcaption>
              <span>이번 주 운동</span>
            </figcaption>
            <p className={styles.reportNumber}>
              3 <small>회 / 2시간 34분</small>
            </p>
            <div
              className={styles.workoutWeek}
              role="img"
              aria-label="운동 기록 예시. 월요일, 수요일, 금요일에 운동했어요."
            >
              {week.map(({ day, workout }) => (
                <div key={day}>
                  <span data-active={workout} aria-hidden="true">
                    {workout ? '✓' : '·'}
                  </span>
                  <small>{day}</small>
                </div>
              ))}
            </div>
          </figure>
          <p className={styles.reportExample}>리포트 예시</p>
        </div>
      </div>
    </section>
  );
}
