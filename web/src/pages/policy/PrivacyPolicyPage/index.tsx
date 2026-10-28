/*
 * 개인정보처리방침(`/privacy`, S15P31E101-278). Play 등록에 필요한 공개 URL이라 로그인 없이 연다.
 *
 * 레이아웃과 가드 없이 단독으로 보이고, 대시보드·관리자 화면 수 상한(ADR-10)에 넣지 않는다. 서버를 호출하지 않는다.
 * 처리 항목은 Play 데이터 보안 답변 중 지금 구현된 것만 적는다. 보관과 탈퇴 처리는 REQ-NF-09와 Q-NF-04를 따르고,
 * 처리 기간 문구는 계정 삭제 안내(`/account-deletion`)와 같게 둔다. 처리 흐름이 바뀌면(외부 AI 호출, 알림 토큰,
 * 심박 등) 이 문서와 시행일을 함께 고친다.
 */
import { Link } from 'react-router';
import { path } from '../../../routes/paths';
import styles from '../policy.module.css';

const CONTACT_EMAIL = 'ssafykkugi@gmail.com';
const EFFECTIVE_DATE = '2026년 10월 28일';

export default function PrivacyPolicyPage() {
  return (
    <main className={styles.page}>
      <header className={styles.header}>
        <h1 className={styles.title}>꾸기 개인정보처리방침</h1>
        <p className={styles.lead}>
          꾸기 팀은 꾸기 앱과 웹을 쓰는 분의 개인정보를 이 방침에 따라 처리해요. 필요한 만큼만 받고,
          정한 목적에만 쓰고, 필요가 없어지면 지워요.
        </p>
      </header>

      <section className={styles.section} aria-labelledby="privacy-purpose">
        <h2 id="privacy-purpose" className={styles.heading}>
          1. 개인정보를 처리하는 목적
        </h2>
        <ul className={styles.list}>
          <li>회원 가입과 로그인, 회원 확인, 탈퇴 처리</li>
          <li>식사·운동·체중 기록 저장과 하루 영양 합계 계산</li>
          <li>건강 목표와 신체 정보에 맞춘 하루 칼로리 목표와 운동 루틴 제안</li>
          <li>사진 속 음식 인식과 인식 모델 개선, 관리자의 인식 결과 검수</li>
          <li>문의 응답과 서비스 장애 대응</li>
        </ul>
      </section>

      <section className={styles.section} aria-labelledby="privacy-items">
        <h2 id="privacy-items" className={styles.heading}>
          2. 처리하는 개인정보 항목
        </h2>
        <p id="privacy-items-required">회원 가입과 서비스 이용에 아래 정보를 처리해요.</p>
        <ul className={styles.list} aria-labelledby="privacy-items-required">
          <li>소셜 로그인 정보: 카카오 또는 구글 계정의 회원 식별자</li>
          <li>소셜 계정 이메일 주소(소셜 서비스가 제공하는 경우에만)</li>
          <li>닉네임</li>
          <li>프로필: 건강 목표, 성별, 생년월일, 키, 몸무게, 활동량</li>
          <li>체중 기록</li>
          <li>
            운동 기록: 루틴과 운동 일정, 운동 종목, 세트별 무게·횟수·시간, 운동 시작·종료 시각
          </li>
          <li>식사 기록: 음식 이름과 양, 영양 정보, 먹은 시각, 끼니 구분</li>
          <li>식사 사진과 그 사진에서 음식을 알아본 인식 결과, 회원이 고친 값</li>
        </ul>
        <p id="privacy-items-generated">위 정보로 꾸기가 아래 정보를 만들어 함께 보관해요.</p>
        <ul className={styles.list} aria-labelledby="privacy-items-generated">
          <li>코칭 기록: 목표 칼로리와 영양 비율, 하루 목표, 주간 운동 목표와 달성 판정</li>
          <li>꾸기 성장 기록: 하루·주간 목표 달성 판정과 연속 기록</li>
        </ul>
        <p>
          워치에서 기록한 운동은 폰으로 옮긴 뒤에만 서버로 보내요. 워치는 서버와 직접 통신하지
          않아요.
        </p>
        <p>
          서비스를 쓰는 동안 접속 IP 주소, 접속 시각, 요청 기록, 오류 기록 같은 운영 기록이 자동으로
          만들어져요. 광고나 이용 행태 분석을 위한 추적 도구는 쓰지 않아요.
        </p>
        <p className={styles.notice}>
          식사 사진에는 음식 말고도 얼굴처럼 누구인지 알아볼 수 있는 모습이 함께 찍힐 수 있어요.
          꾸기는 사진에 찍힌 모습을 지우지 않아요. 음식을 찍을 때 사람이 나오지 않게 해 주세요. 사진
          파일에 촬영 위치(GPS)가 들어 있으면 원본 사진에 함께 저장돼요. 관리자에게 사진을 보여 줄
          때는 위치 정보를 지워요.
        </p>
      </section>

      <section className={styles.section} aria-labelledby="privacy-retention">
        <h2 id="privacy-retention" className={styles.heading}>
          3. 보유·이용 기간
        </h2>
        <p>회원의 개인정보는 탈퇴할 때까지 보관하고, 탈퇴하면 아래처럼 처리해요.</p>
        <ul className={styles.list}>
          <li>
            회원이 식사 기록을 지우거나 사진을 인식만 하고 저장하지 않아도, 식사 사진과 인식 결과,
            회원이 마지막으로 저장한 값은 지우지 않고 보관해요.
          </li>
          <li>
            탈퇴하면 사진으로 남긴 식사 기록(식사 사진, 사진 인식 결과, 회원이 고친 값, 음식 이름과
            양, 먹은 시각, 끼니 구분)은 회원과의 연결을 끊어 누구의 기록인지 알 수 없게 한
            뒤(비식별화) 꾸기 서비스를 종료할 때까지 보관해요. 통계, 음식 인식 모델 개선, 관리자
            검수에만 써요.
          </li>
          <li>
            그 밖의 개인정보(닉네임과 프로필, 소셜 계정 연결 정보, 체중·운동·코칭·성장 기록, 사진
            없이 남긴 식사 기록)는 지워요.
          </li>
          <li>
            탈퇴하면 바로 처리해요. 처리 중에 늦게 저장되었거나 처리에 실패해 남은 데이터도 탈퇴 후
            최대 2일 안에 같은 방식으로 지우거나 비식별화해요.
          </li>
          <li>운영 기록은 장애 대응과 보안 점검에 필요한 짧은 기간만 보관하고 자동으로 지워요.</li>
        </ul>
      </section>

      <section className={styles.section} aria-labelledby="privacy-destruction">
        <h2 id="privacy-destruction" className={styles.heading}>
          4. 개인정보를 파기하는 절차와 방법
        </h2>
        <p>
          보유 기간이 끝났거나 처리 목적을 이룬 개인정보는 위 기간 안에 데이터베이스에서 지워 다시
          살릴 수 없게 해요. 꾸기는 개인정보를 종이 문서로 보관하지 않아요.
        </p>
      </section>

      <section className={styles.section} aria-labelledby="privacy-third-party">
        <h2 id="privacy-third-party" className={styles.heading}>
          5. 개인정보의 제3자 제공과 처리 위탁
        </h2>
        <p>꾸기는 회원의 개인정보를 다른 회사나 기관에 제공하지 않아요.</p>
        <p>서비스 운영을 위해 아래 업무를 맡기고 있어요.</p>
        <table className={styles.table}>
          <caption className={styles.lead}>처리 위탁</caption>
          <thead>
            <tr>
              <th scope="col">맡은 곳</th>
              <th scope="col">맡긴 업무</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td>Amazon Web Services(AWS)</td>
              <td>서버 운영과 데이터 보관(Amazon Lightsail, SSAFY가 제공하는 Amazon EC2)</td>
            </tr>
          </tbody>
        </table>
        <p>
          로그인할 때는 카카오와 구글이 회원 확인 결과를 꾸기에 알려 줘요. 이 과정에서 각 회사가
          처리하는 정보는 그 회사의 개인정보처리방침을 따라요.
        </p>
      </section>

      <section className={styles.section} aria-labelledby="privacy-rights">
        <h2 id="privacy-rights" className={styles.heading}>
          6. 회원의 권리와 행사 방법
        </h2>
        <ul className={styles.list}>
          <li>회원은 앱에서 자기 프로필과 기록을 볼 수 있어요.</li>
          <li>회원은 앱의 마이 탭에서 언제든 탈퇴해 개인정보 삭제를 요청할 수 있어요.</li>
          <li>
            앱을 쓸 수 없다면{' '}
            <a className={styles.link} href={`mailto:${CONTACT_EMAIL}`}>
              {CONTACT_EMAIL}
            </a>
            로 열람, 정정, 삭제, 처리 정지를 요청할 수 있어요. 요청을 받은 날부터 10일 이내에
            처리하고 결과를 답장으로 알려 드려요.
          </li>
        </ul>
        <p>
          탈퇴 방법과 지워지는 데이터는{' '}
          <Link className={styles.link} to={path.accountDeletion()}>
            꾸기 계정 삭제 안내
          </Link>
          에서 자세히 볼 수 있어요.
        </p>
      </section>

      <section className={styles.section} aria-labelledby="privacy-security">
        <h2 id="privacy-security" className={styles.heading}>
          7. 개인정보를 안전하게 지키는 조치
        </h2>
        <ul className={styles.list}>
          <li>앱·웹과 서버 사이의 통신을 암호화(HTTPS)해요.</li>
          <li>데이터베이스는 외부에서 바로 접속할 수 없는 서버에 두고, 접근할 사람을 제한해요.</li>
          <li>로그인 정보는 폰 안에서 암호화해 저장해요.</li>
          <li>관리자에게 식사 사진을 보여 줄 때 위치 정보(GPS)를 지워요.</li>
        </ul>
      </section>

      <section className={styles.section} aria-labelledby="privacy-children">
        <h2 id="privacy-children" className={styles.heading}>
          8. 만 14세 미만 아동
        </h2>
        <p>꾸기는 만 14세 미만 아동이 이용할 수 없어요.</p>
      </section>

      <section className={styles.section} aria-labelledby="privacy-officer">
        <h2 id="privacy-officer" className={styles.heading}>
          9. 개인정보 보호책임자
        </h2>
        <p>
          개인정보 보호책임자는 꾸기 팀(SSAFY 15기 E101)이에요. 개인정보에 관한 문의, 불만, 피해
          구제 요청은{' '}
          <a className={styles.link} href={`mailto:${CONTACT_EMAIL}`}>
            {CONTACT_EMAIL}
          </a>
          로 보내 주세요.
        </p>
      </section>

      <section className={styles.section} aria-labelledby="privacy-remedy">
        <h2 id="privacy-remedy" className={styles.heading}>
          10. 권익침해 구제 방법
        </h2>
        <p>개인정보 침해에 대한 상담이나 신고는 아래 기관에도 할 수 있어요.</p>
        <ul className={styles.list}>
          <li>개인정보침해신고센터: (국번 없이) 118, privacy.kisa.or.kr</li>
          <li>개인정보분쟁조정위원회: 1833-6972, www.kopico.go.kr</li>
          <li>대검찰청: (국번 없이) 1301, www.spo.go.kr</li>
          <li>경찰청: (국번 없이) 182, ecrm.police.go.kr</li>
        </ul>
      </section>

      <section className={styles.section} aria-labelledby="privacy-changes">
        <h2 id="privacy-changes" className={styles.heading}>
          11. 방침의 변경
        </h2>
        <p>
          이 방침을 바꾸면 시행하기 전에 이 페이지에 알려요. 이 방침은 {EFFECTIVE_DATE}부터
          시행해요.
        </p>
      </section>

      <footer className={styles.footer}>
        <Link className={styles.link} to={path.accountDeletion()}>
          계정 삭제 안내
        </Link>
        <Link className={styles.link} to={path.landing()}>
          꾸기 홈으로
        </Link>
      </footer>
    </main>
  );
}
