/*
 * 기능 장면. 화면을 고정한 채 스크롤하면 기능 네 가지가 차례로 바뀐다. 폰 화면, 설명, 꾸기 포즈가 함께 바뀐다.
 * 폰 화면은 2026-11-03에 지운 이전 화면 설계(SEED 디자인)를 캡처한 그림이다(`public/screens/`).
 * 디자인 기준은 docs/ui/꾸기-화면-설계-G.html이며, 캡처를 시안 G로 바꾸는 일은 후속이다.
 * 설명 글이 내용을 전하므로 화면 그림은 읽히지 않는다. 꾸기 포즈는 반복 애니메이션이다(KkugiPose).
 */
import { useRef } from 'react';
import { FEATURES, screenSrc } from './content';
import KkugiPose from './KkugiPose';
import styles from './LandingPage.module.css';
import { useScrollProgress } from './useScrollProgress';

export default function FeatureScene() {
  const trackRef = useRef<HTMLElement>(null);
  useScrollProgress(trackRef, FEATURES.length);

  return (
    <section
      ref={trackRef}
      id="features"
      className={styles.featureTrack}
      aria-label="꾸기의 기능"
      data-step="0"
    >
      <div className={styles.featureStage}>
        <div className={styles.phoneWrap}>
          <div className={styles.phone} aria-hidden="true">
            <div className={styles.phoneViewport}>
              {FEATURES.map((feature) => (
                <img
                  key={feature.id}
                  className={styles.phoneScreen}
                  src={screenSrc(feature.id)}
                  alt=""
                  width={642}
                  height={1398}
                  loading="lazy"
                />
              ))}
            </div>
          </div>
          {FEATURES.map((feature, index) => (
            <KkugiPose
              index={index}
              key={feature.id}
              className={styles.featurePose}
              pose={feature.pose}
              alt={feature.poseAlt}
              width={feature.poseWidth}
              height={feature.poseHeight}
            />
          ))}
        </div>
        <div className={styles.featureCopies}>
          {FEATURES.map((feature) => (
            <div key={feature.id} className={styles.featureCopy}>
              <p className={styles.eyebrow}>{feature.label}</p>
              <h2 className={styles.sceneTitle}>{feature.title}</h2>
              <p className={styles.sceneDescription}>{feature.description}</p>
            </div>
          ))}
          <ol className={styles.stepDots} aria-hidden="true">
            {FEATURES.map((feature) => (
              <li key={feature.id} />
            ))}
          </ol>
        </div>
      </div>
    </section>
  );
}
