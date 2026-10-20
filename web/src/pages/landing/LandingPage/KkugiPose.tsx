/*
 * 움직이는 꾸기. 브라우저에 따라 세 가지 중 하나를 보인다.
 * - 모션 감소 설정: 정지 그림(`public/kkugi/<포즈>.webp`)
 * - WebKit(사파리와 iOS의 모든 브라우저): WebM 투명도를 그리지 않으므로 투명 애니메이션 WebP(`<포즈>-loop.webp`)
 * - 그 밖: 투명 WebM 영상(`<포즈>-loop.webm`). 같은 애니메이션이 WebP보다 몇 배 작다.
 *   화면 가까이 오면 받아서 재생하고, 화면을 벗어나면 멈춘다.
 * 반복 애니메이션은 Higgsfield로 만든 영상을 크로마키로 딴 것이다(docs/assets/kkugi-character/README.md).
 */
import { useEffect, useRef, useState } from 'react';
import { POSE_VIDEO_SIZE, poseLoopSrc, posePosterSrc, poseSrc, poseVideoSrc } from './content';

type MotionMode = 'still' | 'webp' | 'video';

function detectMotionMode(): MotionMode {
  if (
    typeof window.matchMedia === 'function' &&
    window.matchMedia('(prefers-reduced-motion: reduce)').matches
  ) {
    return 'still';
  }
  const userAgent = window.navigator.userAgent;
  const webKitOnly =
    /AppleWebKit/.test(userAgent) && !/(Chrome|Chromium|Edg|OPR)\//.test(userAgent);
  return webKitOnly ? 'webp' : 'video';
}

function tryPlay(video: HTMLVideoElement) {
  try {
    void video.play()?.catch(() => {});
  } catch {
    // 재생할 수 없는 환경(테스트 등)에서는 포스터 그림이 남는다
  }
}

interface KkugiPoseProps {
  pose: string;
  alt: string;
  width: number;
  height: number;
  className?: string;
  lazy?: boolean;
  index?: number;
}

function LoopVideo({ pose, alt, width, height, className, lazy = true, index }: KkugiPoseProps) {
  const videoRef = useRef<HTMLVideoElement>(null);

  useEffect(() => {
    const video = videoRef.current;
    if (!video) {
      return;
    }
    const start = () => {
      if (!video.getAttribute('src')) {
        video.src = poseVideoSrc(pose);
      }
      tryPlay(video);
    };
    if (typeof IntersectionObserver === 'undefined') {
      start();
      return;
    }
    const observer = new IntersectionObserver(
      ([entry]) => {
        if (entry.isIntersecting) {
          start();
        } else {
          video.pause();
        }
      },
      { rootMargin: lazy ? '600px 0px' : '100% 0px' },
    );
    observer.observe(video);
    return () => observer.disconnect();
  }, [pose, lazy]);

  // 영상 요소에는 그림 역할을 줄 수 없으므로 감싸는 요소가 이름을 갖고, 영상은 읽히지 않게 한다
  return (
    <span role="img" aria-label={alt}>
      <video
        ref={videoRef}
        className={className}
        poster={posePosterSrc(pose)}
        width={POSE_VIDEO_SIZE[pose]?.width ?? width}
        height={POSE_VIDEO_SIZE[pose]?.height ?? height}
        aria-hidden="true"
        data-index={index}
        muted
        loop
        playsInline
        preload="none"
      />
    </span>
  );
}

export default function KkugiPose(props: KkugiPoseProps) {
  const [mode] = useState(detectMotionMode);
  const { pose, alt, width, height, className, lazy = true, index } = props;

  if (mode === 'video') {
    return <LoopVideo {...props} />;
  }
  const image = (
    <img
      className={className}
      src={poseSrc(pose)}
      alt={alt}
      width={width}
      height={height}
      loading={lazy ? 'lazy' : undefined}
      data-index={index}
    />
  );
  if (mode === 'still') {
    return image;
  }
  return (
    <picture>
      <source
        srcSet={poseLoopSrc(pose)}
        type="image/webp"
        media="(prefers-reduced-motion: no-preference)"
      />
      {image}
    </picture>
  );
}
