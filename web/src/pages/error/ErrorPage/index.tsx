/*
 * 라우트를 그리다 오류가 났을 때의 500 화면(라우터 errorElement). 오류 내용은 화면에 보이지 않는다.
 * 레이아웃 없이 단독으로 보인다.
 */
import { Link } from 'react-router';
import ErrorScreen from '../../../components/ErrorScreen';
import { path } from '../../../routes/paths';

export default function ErrorPage() {
  return (
    <ErrorScreen code="500" image="kkugi/error-500.png">
      <p>앗, 잠시 문제가 생겨서 페이지를 보여 드릴 수 없어요.</p>
      <p>
        잠시 후{' '}
        <button type="button" onClick={() => window.location.reload()}>
          다시 시도
        </button>
        하거나 <Link to={path.landing()}>홈</Link>으로 돌아가 주세요.
      </p>
    </ErrorScreen>
  );
}
