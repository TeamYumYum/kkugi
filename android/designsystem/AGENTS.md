# android/designsystem AGENTS.md

이 문서는 `android/designsystem/`(폰 전용 공통 UI 모듈)에만 해당하는 내용을 정한다. android 공통 규칙은
[android/AGENTS.md](../AGENTS.md)에 있으며, 이 문서보다 먼저 읽는다.

## 1. 기준 문서

- [ADR-0018](../../docs/adr/0018-phone-designsystem-module.md): 이 모듈에 무엇을 두고 누가 의존하는지 확인할 때 읽는다.
- [시안 G 화면 설계](../../docs/ui/꾸기-화면-설계-G.html), [디자인 규격](../../docs/design-system.md), 루트 [DESIGN.md](../../DESIGN.md): 테마 값이나 공통 컴포넌트를 만들거나 바꿀 때 읽는다.
  값과 모양의 기준은 시안 G HTML이다. 지금 구현된 토큰과 부품은 기준이 아니며, 시안과 다르면 구현을 고친다.

## 2. 검증

- 작업 중 빠른 확인: `android/gradlew -p android :designsystem:check`를 실행한다.
  이 모듈은 `:app`과 feature가 함께 쓰므로 둘의 `check`도 함께 실행하는 것이 좋다.
- 작업 완료 전 필수(`harness.json`의 `verify`): `android/gradlew -p android ktlintCheck :konsist-test:test`를 실행한다.
- CI 전용: 모듈별 `check`(Lint, debug·release 단위 테스트)는 MR의 `verify-android`와 매일 밤 `nightly-android`가 돈다. 자세한 범위는 [android 공통 문서](../AGENTS.md) 2장에 있다.

## 3. 엄격 트리거

android 공통 트리거 외에 추가 트리거는 없다.

## 4. 이 영역에서 특히 볼 관점

android 공통 관점에 더하여, 공통 컴포넌트가 시안 G HTML과 디자인 규격의 값(색, 글자, 간격, 터치 영역 48dp)을 그대로 쓰는지 확인한다. [사람]

## 5. 영역 규칙

- 이 모듈은 폰 앱의 공통 UI 모듈이다(ADR-0018). 워치 모듈은 ADR-0031에 따라 제거했다.
- 색, 글자, 간격 값의 원본은 `:core`의 토큰 객체다. 이 모듈은 그 값을 Compose와 Material 3 테마로 연결한다.
  Android 생산 이관 화면은 [G 규격](G-DESIGN.md)을 우선한다. Route에서 `GTheme`으로 감싸고 G 공통 부품을 조합한다.
  G 값은 `KkugiG*Tokens`에 두며, 이 토큰은 시안 G HTML을 옮긴 구현이다. 화면은 `GTheme.colors`, `typography`, `spacing`, `radius`를 사용한다.
  이관 중에는 `GTheme`와 `KkugiTheme`를 공존시킨다. 아직 이관하지 않은 화면은 기존 토큰과 부품을 유지한다.
  기존 테마의 공개 API는 유지한다. 최종 목표는 단일 G 테마이며 제거 조건은 [ADR-0033 제안](../../docs/adr/0033-android-design-g-adoption.md)에 있다.
  생산·미리보기·테스트 참조가 사라지고 전체 검증을 통과한 뒤 별도 작업에서 기존 테마를 제거한다.
- 기존 아이콘(`res/drawable/kkugi_ic_*.xml`, `icon/KkugiIcons.kt`)은 2026-11-03에 지운 이전 화면 설계의 SEED 아이콘을 옮긴 것이다. 새 화면은 G 아이콘(`GIcon`)을 쓴다. 기존 아이콘을 고칠 때는
  같은 형식(24 × 24, 검은 채움, 쓰는 쪽에서 색 입힘)을 따른다. 추가한 아이콘은 `KkugiIcons.all`에 넣는다.
  라이선스(Apache-2.0)와 NOTICE는 `third_party/seed-icon/`에 있다. NOTICE에 따라 당근 로고·캐릭터 같은 브랜드 리소스는 쓰지 않는다.
- 새 G 부품은 `g/GCatalog`에 예시를 추가한다. 기존 테마의 새 부품은 `catalog/KkugiCatalog`에 예시를 추가한다.
- 글꼴 파일(`res/font/pretendard_*.otf`)은 Pretendard 원본 그대로다. SIL OFL의 예약 글꼴 이름 조항 때문에 서브셋 등으로
  고치면 이름을 Pretendard로 둘 수 없다. 라이선스 원문은 `third_party/pretendard/LICENSE.txt`에 함께 둔다.
- 이 모듈은 공통 경로다. 테마와 공통 컴포넌트를 바꾼 MR은 Android 공통 담당이 필수 리뷰어다([Git 컨벤션 4장](../../convention/git-convention.md#리뷰어와-병합-조건), [역할 분배](../../docs/roles.md)).
- Konsist 고정 규칙(`GlobalScope` 금지, Screen이 ViewModel을 받지 않기 등)의 검사 범위는 아직 app·core·feature뿐이다.
  그래서 이 모듈은 검사받지 않는다. 규칙 파일은 키트가 관리하므로 범위는 키트로만 넓힌다. 그때까지 리뷰에서 사람이 이 규칙을 확인한다.
