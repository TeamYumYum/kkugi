# 시안 G 공통 UI 기반

Android 생산 화면은 이 문서의 G 규격을 우선한다. 이관 중에는 `GTheme`와 기존 `KkugiTheme`를 공존시킨다.
화면의 Route에서 `GTheme`으로 감싼 뒤 공통 G 부품을 조합한다. 아직 이관하지 않은 화면은 기존 테마를 유지한다.
최종 목표는 단일 G 테마이다. 제거 조건은 [ADR-0033 제안](../../docs/adr/0033-android-design-g-adoption.md)에 기록한다.

**디자인의 기준은 [시안 G 화면 설계 HTML](../../docs/ui/꾸기-화면-설계-G.html)이다.** 이 문서와 G 부품, `KkugiG*Tokens`는 그 시안을 옮긴 구현이다.
구현은 시안과 똑같지 않으므로 구현된 화면이나 토큰을 디자인의 근거로 쓰지 않는다. 구현이 시안과 다르면 구현을 고친다.
의도적으로 다르게 둔 것은 아래 "원본과의 의도적 차이" 표에만 적는다. 값의 요약은 [디자인 규격](../../docs/design-system.md)에 있다.

[생산 화면 이관 현황](../G-UI-MIGRATION.md)은 화면별 차이와 공통 부품 후속 요청, 기존 테마 정리 조건을 안내한다.

## 원본과 출처

기준은 [`docs/ui/꾸기-화면-설계-G.html`](../../docs/ui/꾸기-화면-설계-G.html)의 시안 G, 2026-10-28이다. 받은 원본(CRLF)의 SHA-256은 `6411042675f9c56a56e949b9ad4efc72f710df071014f4e8485dd2aabc7b2058`이다. 2026-11-03에 내용을 고치지 않고 저장소에 넣었다(S15P31E101-481). 저장소 규칙에 따라 줄바꿈만 LF로 바뀌어 저장소 파일의 SHA-256은 `705d750d24008c3ad694cf17dc16141a9a3a1deba02081aaf658d7adb7c56ba0`이다. 2026-11-11에 시안 HTML에 화면을 더하고 폐기한 화면을 지웠다(S15P31E101-639). 이 문서의 토큰과 아이콘은 2026-10-28 원본에서 옮긴 것이고, 새 화면의 부품은 아직 옮기지 않았다.

캐릭터 WebP 15개는 HTML `K` 객체의 base64를 그대로 디코딩했다. 선형 아이콘 33개는 HTML `P` 객체의 원본 도형을 VectorDrawable로 옮겼다. 워치 아이콘은 제외했다. 별도 `flameF` helper의 채움 아이콘도 추가해 총 34개이다. `GFlame`과 `GIcon("flame")`은 바깥색만 바꾸며 흰색 안쪽 불꽃을 보존한다. 선 끝과 연결은 round, 기본 선 너비는 2, 뷰포트는 24×24이다. 원본 캐릭터와 아이콘은 사용자 제공 디자인 자산이며, SEED 라이선스 자산으로 재분류하지 않는다. 외부 재배포 권한은 이 작업에서 새로 확정하지 않는다.

다음 명령으로 원본 HTML에서 다시 추출할 수 있다.

```powershell
node android/designsystem/tools/extract-g-assets.cjs docs/ui/꾸기-화면-설계-G.html
```

스크립트는 원본을 읽기만 하며 이미지 데이터를 로그로 출력하지 않는다. Noto Sans KR는 공식 Google Fonts 저장소에서 원본을 내려받았다. 파일 지문과 라이선스는 [글꼴 출처](third_party/noto-sans-kr/README.md)에 있다.

## 토큰과 사용

구현 값은 `:core`의 `KkugiGColorTokens`, `KkugiGDimenTokens`, `KkugiGTypeTokens`에 둔다. 이 값이 시안과 다르면 토큰을 고친다. `:designsystem`의 `GTheme`은 이 값을 Compose와 Material 테마에 연결한다. 기능 화면은 `GTheme.colors`, `spacing`, `radius`, `typography`를 사용한다.

- 배경 `#F5F7FA`, 카드 흰색, 본문 `#1F2328`, 보조 글자 `#868E96`, 구분선 `#E9ECEF`을 쓴다.
- 강조는 파랑 `#5AA5F0`, 진한 파랑 `#2E6DB4`, 연한 파랑 `#E7F2FE`이다. 하늘색과 분홍색은 캐릭터 장면과 스트릭에 쓴다.
- 기본 버튼은 HTML `.cta`와 같은 진한 잉크색이며 높이는 52dp, 모양은 알약이다. 파랑 버튼은 `GButtonTone.Primary`를 명시한다. 입력창은 별도의 14dp 모서리이다.
- 글꼴은 Noto Sans KR이며 원본의 600·800·900 굵기를 포함한다. 기본 본문은 13sp, 입력값은 15sp, 스트릭 강조 숫자는 38sp·900 굵기이다. 줄 높이는 1.45배, 자간은 -0.01em이다.
- 화면 좌우 여백은 18dp, 카드 모서리는 16dp, 카드 안쪽 여백은 14dp, 시트 위 모서리는 원본 `.sheet`의 26dp이다. 홈 요약의 `.gsh` 24dp와 구분한다.
- 모달 스크림은 원본 rgba(31,35,40,.45)이며, 비활성 CTA는 배경 `#D5DAE0`·흰 글자이다.
- 시트는 처음부터 펼쳐 열린다. 내용은 스크롤할 수 있어 작은 화면과 큰 글씨에서도 아래 확인 버튼에 접근할 수 있다. W8의 초기 반열림에서 버튼이 잘리는 에뮬레이터 결함을 수정한 결과다.
- 외부 라벨은 편집 필드의 접근성 이름으로 연결한다. 보조기술 초점에서 라벨과 현재 편집값을 함께 확인할 수 있게 하며, 시각적 라벨을 중복 낭독하지 않는다.

공개 부품은 `com.nyamnyam.designsystem.g`에 있다. `GText`, `GButton`, `GCard`, `GTextField`, `GChip`, `GIcon`, `GIconButton`, `GCharacter`, `GAppBar`, `GSheet`, `GCallout`, `GSpeechBubble`, `GGridBackground`, `GProgressBar`, `GProgressRing`, `GSectionHeading`, `GSelectionCard`, `GStreakDays`를 조합한다. `GCatalog`에는 각 부품, 원본 자산과 로컬 조작 예시가 있다. 기존 `KkugiCatalog`에서도 별도 G 절을 통해 확인한다.

## 원본과의 의도적 차이

| 화면 ID | 설계 | 구현 | 이유와 근거 | 후속 조건 |
| --- | --- | --- | --- | --- |
| 공통 | HTML px와 고정 폰 프레임 | dp·sp, 시스템 글자 확대와 가변 화면 | Android 접근성과 사용자 플랜 D7 | 기능 단위 화면 비교에서 잘림 점검 |
| 공통 | 30px 칩, 32px 앱바, 22px 아이콘 버튼처럼 작은 조작 요소 | 보이는 크기와 레이아웃은 HTML 그대로다. `GTheme`이 Material의 48dp 레이아웃 확장(`LocalMinimumInteractiveComponentSize`)을 끄고, 누르는 영역만 Compose 히트 테스트(`ViewConfiguration.minimumTouchTargetSize` 48dp)가 레이아웃 밖으로 넓힌다 | 시안 모양과 영역 규칙의 48dp 터치 영역을 함께 지킨다 | 넓힌 영역이 부모의 clip에 잘리지 않는지, 이웃 요소와 겹칠 때 가까운 쪽이 눌리는지 화면 비교에서 확인 |
| 공통 아이콘 | SVG path·circle·rect | 같은 좌표의 VectorDrawable path | Android 원본 벡터 지원 | 크기별 에뮬레이터 대조 |
| 공통 카드 | CSS `0 1px 3px rgba(31,35,40,.05)` 그림자 | elevation 없이 `Modifier.dropShadow`로 같은 값(아래 1, 흐림 3, 색 .05)을 그린다. CSS 흐림(표준편차 = 흐림/2)을 Android 흐림 반경(σ = 0.57735 × 반경 + 0.5)으로 환산한다(`GEffects.kt`) | Compose `Shadow.radius`는 CSS blur와 뜻이 달라 그대로 넣으면 더 흐려진다 | 브라우저와 에뮬레이터 나란히 대조 |
| S2·S4·Y2 | 14px 둥근 HTML 입력 면 | 같은 모서리와 색의 Android 입력 부품 | 키보드와 접근성 지원 | 입력 높이·커서·큰 글씨 비교 |
| R1~R4·W7 | 워치 UI와 아이콘 | 공통 자산에서 워치 아이콘 제외 | 사용자 지시 | 폰 화면의 워치 흔적도 제거 |

## 생산 상태와 접근성

`GLoadingState`, `GErrorState`, `GEmptyState`, `GOfflineBanner`로 기능 화면의 공통 상태를 표시한다.
E2 오류 부품은 재시도 콜백을 받는다. 홈 이동은 목적지가 있는 호출자만 제공한다.
기록 보존 문구와 E1의 마지막 조회 시각은 호출자가 확인한 실제 상태만 전달한다.
오프라인 배너는 연결 상태를 알리며 저장·촬영 허용 정책을 결정하지 않는다.
오류의 내부 원인과 서버 응답 원문은 사용자 문구로 전달하지 않는다.

조작 영역은 48dp 이상이며 글자는 시스템 크기를 따른다. 본문과 버튼은 여러 줄로 늘어날 수 있다.
화면은 360dp 폭과 fontScale 1.3에서 스크롤로 모든 행동에 접근할 수 있어야 한다.
아이콘 버튼에는 동작을 설명하는 contentDescription을 전달한다. 장식 이미지는 null로 둔다.
카탈로그의 예시 값과 선택은 서버 데이터나 저장 성공을 나타내지 않는다.

## 시제품 이력

초기 시제품은 API 후속 화면 M2~M6, M9, W2, W7, C3, C4, Y3, R1~R4를 기반 부품의 사용 대상에서 제외했다.
이는 당시 범위의 기록이다. 생산 이관 범위는 사용자 결정과 현재 계약을 따른다.
현재 H4·W2·C1·C3·C4는 API 후속으로 남기며 진입 버튼도 제공하지 않는다.
워치·Health Connect와 계약에 없는 인식 일치율·탐지 상자·표준 인분·PR·소모 kcal·예상 시간·심박은 표시하지 않는다.
