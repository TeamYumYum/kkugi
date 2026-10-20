/*
 * 랜딩 문구, 링크, 연출 데이터. 기능 소개는 요구사항 명세의 범위 안에서만 쓴다(Meal 사진 기록, REQ-WORKOUT-07·08,
 * REQ-COACH-09·11, Growth 스트릭).
 */

/** Android 앱 내려받기 주소. 배포 주소가 정해지기 전에는 비워 두고, 비어 있으면 "곧 공개돼요"를 보인다 */
export const APK_DOWNLOAD_URL = '';

export const TEAM_BLOG_URL = 'https://teamyumyum.github.io';

/** 꾸기 포즈 그림. `public/kkugi/`의 웹 사본이다(docs/assets/kkugi-character/README.md) */
export function poseSrc(pose: string) {
  return `/kkugi/${pose}.webp`;
}

/** 꾸기 반복 애니메이션. 투명 배경 애니메이션 WebP다(WebKit용) */
export function poseLoopSrc(pose: string) {
  return `/kkugi/${pose}-loop.webp`;
}

/** 꾸기 반복 영상. 투명 배경 WebM(VP9)이다 */
export function poseVideoSrc(pose: string) {
  return `/kkugi/${pose}-loop.webm`;
}

/** 반복 영상의 첫 프레임. 영상과 자른 영역이 같아 재생이 시작될 때 튀지 않는다 */
export function posePosterSrc(pose: string) {
  return `/kkugi/${pose}-poster.webp`;
}

/** 반복 영상과 첫 프레임의 크기. 영상을 받기 전에 자리를 잡는 데 쓴다 */
export const POSE_VIDEO_SIZE: Record<string, { width: number; height: number }> = {
  wave: { width: 581, height: 600 },
  phone: { width: 595, height: 600 },
  camera: { width: 442, height: 480 },
  hiking: { width: 435, height: 480 },
  laptop: { width: 568, height: 480 },
  heart: { width: 490, height: 480 },
};

export type FeatureScreen = 'meal' | 'workout' | 'goal' | 'streak';

/** 기능별 앱 화면. 화면 설계의 실제 화면을 캡처한 것이다 */
export function screenSrc(screen: FeatureScreen) {
  return `/screens/${screen}.webp`;
}

export interface Feature {
  id: FeatureScreen;
  label: string;
  title: string;
  description: string;
  pose: string;
  poseAlt: string;
  /** 그림이 자리를 미리 잡도록 `public/kkugi/` 사본의 실제 크기를 적는다 */
  poseWidth: number;
  poseHeight: number;
}

export const FEATURES: Feature[] = [
  {
    id: 'meal',
    label: '식사 기록',
    title: '사진 한 장이면 식사 기록 끝',
    description:
      '음식 사진을 찍으면 무슨 음식인지 알아보고 칼로리를 채워 줘요. 사진이 없을 때는 검색해서 기록할 수 있어요.',
    pose: 'camera',
    poseAlt: '카메라를 든 꾸기',
    poseWidth: 433,
    poseHeight: 480,
  },
  {
    id: 'workout',
    label: '운동 기록',
    title: '운동은 손목 위에서',
    description:
      '루틴을 정해 두면 워치에서 바로 운동을 시작하고 세트를 기록해요. 휴대폰과 떨어져 있어도 기록은 남아요.',
    pose: 'hiking',
    poseAlt: '배낭을 메고 걷는 꾸기',
    poseWidth: 382,
    poseHeight: 480,
  },
  {
    id: 'goal',
    label: '하루 목표',
    title: '오늘 얼마나 남았는지 한눈에',
    description:
      '운동한 만큼 반영한 목표 칼로리와 오늘 먹은 양을 나란히 보여 줘요. 한 주가 끝나면 리포트로 정리해 줘요.',
    pose: 'laptop',
    poseAlt: '노트북을 보는 꾸기',
    poseWidth: 480,
    poseHeight: 439,
  },
  {
    id: 'streak',
    label: '꾸준함',
    title: '꾸준할수록 꾸기가 기뻐해요',
    description:
      '하루 목표를 지킨 날은 식단 스트릭으로, 운동 목표를 채운 주는 운동 스트릭으로 쌓여요.',
    pose: 'heart',
    poseAlt: '하트를 안은 꾸기',
    poseWidth: 480,
    poseHeight: 441,
  },
];

/** 첫 장면 달력. 스크롤하면 하루 한 칸씩 발자국 도장이 찍힌다 */
export const STAMP_WEEKDAYS = ['월', '화', '수', '목', '금', '토', '일'];
export const STAMP_DAYS = 28;
