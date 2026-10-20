/*
 * 없는 경로의 404 화면. nginx가 없는 경로에도 index.html을 내주므로 404는 라우터의 `*` 경로가 그린다.
 * 레이아웃 없이 단독으로 보인다.
 */
import { Link } from 'react-router';
import ErrorScreen from '../../../components/ErrorScreen';
import { path } from '../../../routes/paths';

export default function NotFoundPage() {
  return (
    <ErrorScreen code="404" image="kkugi/error-404.png">
      <p>꾸기가 구석구석 찾아봤지만 이 페이지는 없어요.</p>
      <p>
        주소가 바뀌었거나 사라진 페이지예요. <Link to={path.landing()}>홈</Link>으로 돌아가 보세요.
      </p>
    </ErrorScreen>
  );
}
