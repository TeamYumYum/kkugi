/*
 * 계정 삭제 안내(`/account-deletion`, REQ-MEMBER-10, S15P31E101-287). 앱을 쓸 수 없는 사람도 로그인 없이 열어
 * 탈퇴 방법, 지워지는 데이터와 남는 데이터, 메일로 삭제를 요청하는 방법을 확인한다.
 *
 * 레이아웃과 가드 없이 단독으로 보이고, 대시보드·관리자 화면 수 상한(ADR-10)에 넣지 않는다. 서버를 호출하지 않는다.
 * 지워지는 데이터와 남는 데이터는 REQ-NF-09와 Q-NF-04를 따른다. 처리 기간(탈퇴 후 최대 2일, 메일 요청은 받은 날부터
 * 10일 이내)은 개인정보처리방침(`/privacy`)과 같은 문구로 둔다(S15P31E101-278).
 */
import { Link } from 'react-router';
import { path } from '../../../routes/paths';
import styles from '../policy.module.css';

const REQUEST_EMAIL = 'ssafykkugi@gmail.com';
const REQUEST_SUBJECT = '꾸기 계정 삭제 요청';
const REQUEST_MAILTO = `mailto:${REQUEST_EMAIL}?subject=${encodeURIComponent(REQUEST_SUBJECT)}`;

export default function AccountDeletionPage() {
  return (
    <main className={styles.page}>
      <header className={styles.header}>
        <h1 className={styles.title}>꾸기 계정 삭제 안내</h1>
        <p className={styles.lead}>
          꾸기 앱에서 직접 탈퇴할 수 있어요. 앱을 쓸 수 없다면 메일로 계정 삭제를 요청해 주세요.
        </p>
      </header>

      <section className={styles.section} aria-labelledby="deletion-in-app">
        <h2 id="deletion-in-app" className={styles.heading}>
          앱에서 탈퇴하기
        </h2>
        <ol className={styles.list}>
          <li>꾸기 앱에 로그인한 뒤 마이 탭을 열어요.</li>
          <li>마이 탭에서 탈퇴를 선택해요.</li>
          <li>지워지는 데이터와 남는 데이터를 확인하고, 한 번 더 확인하면 탈퇴가 끝나요.</li>
        </ol>
        <p>
          탈퇴하면 그 폰에서 바로 로그아웃돼요. 다른 기기와 웹의 로그인도 곧 끝나고 다시 이어지지
          않아요.
        </p>
      </section>

      <section className={styles.section} aria-labelledby="deletion-deleted">
        <h2 id="deletion-deleted" className={styles.heading}>
          지워지는 데이터
        </h2>
        <p>
          탈퇴하면 아래 데이터를 바로 지워요. 처리 중에 늦게 저장되었거나 처리에 실패해 남은
          데이터도 탈퇴 후 최대 2일 안에 지우거나 비식별화해요.
        </p>
        <ul className={styles.list} aria-labelledby="deletion-deleted">
          <li>프로필(닉네임, 건강 목표, 성별, 생년월일, 키, 몸무게, 활동량)</li>
          <li>로그인에 쓴 소셜 계정 연결 정보(카카오, 구글)</li>
          <li>체중 기록</li>
          <li>운동 기록</li>
          <li>코칭 기록(목표 칼로리와 목표 달성 기록)</li>
          <li>꾸기 성장 기록</li>
          <li>사진 없이 남긴 식사 기록</li>
          <li>알림을 받을 기기 정보(기기 식별자, 알림 토큰)</li>
        </ul>
      </section>

      <section className={styles.section} aria-labelledby="deletion-kept">
        <h2 id="deletion-kept" className={styles.heading}>
          남는 데이터
        </h2>
        <p>
          식사를 기록하려고 찍은 사진과 관련된 아래 데이터는 탈퇴해도 지우지 않아요. 회원과의 연결을
          끊어 누구의 기록인지 알 수 없게 한 뒤(비식별화) 보관해요.
        </p>
        <ul className={styles.list} aria-labelledby="deletion-kept">
          <li>식사 사진(기록에서 지웠거나 저장하지 않은 사진도 포함해요)</li>
          <li>사진에서 음식을 알아본 AI 인식 결과</li>
          <li>회원이 고친 값과 그 식사의 기록(음식 이름과 양, 먹은 시각, 끼니 구분)</li>
        </ul>
        <p>
          <strong>남기는 이유:</strong> 음식 인식 모델 개선과 관리자 검수에 써요.
        </p>
        <p>
          <strong>보관 기간:</strong> 꾸기 서비스를 종료할 때까지 보관해요.
        </p>
        <p className={styles.notice}>
          회원과의 연결은 끊지만, 사진 자체에 얼굴처럼 누구인지 알아볼 수 있는 모습이 찍혀 있다면 그
          모습은 사진에 그대로 남아요. 음식을 찍을 때 사람이 나오지 않게 해 주세요.
        </p>
      </section>

      <section className={styles.section} aria-labelledby="deletion-before">
        <h2 id="deletion-before" className={styles.heading}>
          탈퇴하기 전에 알아 두세요
        </h2>
        <ul className={styles.list}>
          <li>탈퇴는 되돌릴 수 없어요. 지워진 데이터는 복구할 수 없어요.</li>
          <li>
            탈퇴한 뒤 같은 소셜 계정으로 다시 로그인하면 이전 기록이 없는 새 회원으로 가입돼요.
          </li>
        </ul>
      </section>

      <section className={styles.section} aria-labelledby="deletion-by-email">
        <h2 id="deletion-by-email" className={styles.heading}>
          메일로 삭제 요청하기
        </h2>
        <p>
          앱을 쓸 수 없다면{' '}
          <a className={styles.link} href={REQUEST_MAILTO}>
            {REQUEST_EMAIL}
          </a>
          으로 계정 삭제를 요청해 주세요. 메일 제목에 &quot;{REQUEST_SUBJECT}&quot;라고 적어 주세요.
        </p>
        <p id="deletion-identity">본인인지 확인할 수 있게 메일에 아래 정보를 적어 주세요.</p>
        <ul className={styles.list} aria-labelledby="deletion-identity">
          <li>가입할 때 쓴 소셜 로그인 서비스(카카오 또는 구글)</li>
          <li>그 소셜 계정의 이메일 주소</li>
          <li>꾸기에서 쓰던 닉네임(알고 있다면)</li>
        </ul>
        <p className={styles.notice}>
          비밀번호, 인증 코드, 로그인 토큰은 보내지 마세요. 꾸기 팀은 이런 정보를 묻지 않아요.
        </p>
        <p>
          요청을 받은 날부터 10일 이내에 본인인지 확인하고 계정을 삭제한 뒤, 결과를 답장으로 알려
          드려요. 지워지는 데이터와 남는 데이터는 앱에서 탈퇴할 때와 같아요.
        </p>
      </section>

      <footer className={styles.footer}>
        <Link className={styles.link} to={path.privacy()}>
          개인정보처리방침
        </Link>
        <Link className={styles.link} to={path.landing()}>
          꾸기 홈으로
        </Link>
      </footer>
    </main>
  );
}
