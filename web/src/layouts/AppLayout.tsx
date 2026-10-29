/*
 * 사용자 대시보드 레이아웃. 화면(pages/)이 `<main>`을 가지므로 여기서는 머리글과 탐색만 둔다.
 * 대시보드 화면은 6개를 넘기지 않는다(ADR-10). 배치는 관리자와 같은 iCloud 웹 구조다(S15P31E101-293).
 */
import { NavLink, Outlet } from 'react-router';
import { path } from '../routes/paths';
import styles from './Layout.module.css';

export default function AppLayout() {
  return (
    <div className={styles.shell}>
      <header className={styles.header}>
        <span className={styles.brand}>
          <span className={styles.brandMark} aria-hidden="true" />
          냠냠코치
        </span>
      </header>
      <aside className={styles.sidebar}>
        <nav aria-label="주 메뉴">
          <ul className={styles.nav}>
            <li>
              <NavLink className={styles.navLink} to={path.home()} end>
                <HomeIcon />홈
              </NavLink>
            </li>
          </ul>
        </nav>
      </aside>
      <div className={styles.content}>
        <Outlet />
      </div>
    </div>
  );
}

function HomeIcon() {
  return (
    <svg className={styles.navIcon} viewBox="0 0 20 20" fill="none" aria-hidden="true">
      <path
        d="M3 9.5 10 4l7 5.5V16a1 1 0 0 1-1 1h-3.5v-4.5h-5V17H4a1 1 0 0 1-1-1V9.5Z"
        stroke="currentColor"
        strokeWidth="1.6"
        strokeLinejoin="round"
      />
    </svg>
  );
}
