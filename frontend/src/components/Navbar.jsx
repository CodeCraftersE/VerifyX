import { useEffect, useState } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { clearAuth } from '../auth';

const THEME_KEY = 'ai_attendance_theme';

export function useTheme() {
  const [theme, setTheme] = useState(() => {
    const saved = localStorage.getItem(THEME_KEY);
    if (saved === 'light' || saved === 'dark') return saved;
    return 'dark';
  });

  useEffect(() => {
    document.documentElement.setAttribute('data-theme', theme);
    localStorage.setItem(THEME_KEY, theme);
  }, [theme]);

  function toggleTheme() {
    setTheme((prev) => (prev === 'dark' ? 'light' : 'dark'));
  }

  return { theme, toggleTheme };
}

export function ThemeToggle({ theme, onToggle, className = '' }) {
  return (
    <button
      type="button"
      className={`theme-toggle ${className}`}
      onClick={onToggle}
      aria-label={`Switch to ${theme === 'dark' ? 'light' : 'dark'} mode`}
      title={`Switch to ${theme === 'dark' ? 'light' : 'dark'} mode`}
    >
      <span aria-hidden="true">{theme === 'dark' ? '☀' : '◐'}</span>
      <span>{theme === 'dark' ? 'Light' : 'Dark'}</span>
    </button>
  );
}

export function BrandLogo() {
  return (
    <span className="brand-wordmark">
      <span className="brand-verify">Verify</span>
      <span className="brand-x">x</span>
    </span>
  );
}

export default function Navbar({ auth, onLogout, theme, onToggleTheme }) {
  const location = useLocation();
  const navigate = useNavigate();

  function handleLogout() {
    clearAuth();
    onLogout(null);
    navigate('/login');
  }

  return (
    <header className="navbar">
      <div className="brand">
        <BrandLogo />
      </div>
      <nav className="nav-links" aria-label="Primary navigation">
        {auth?.role === 'ADMIN' && (
          <Link
            to="/admin"
            className={`nav-link ${location.pathname === '/admin' ? 'active' : ''}`}
          >
            Admin Dashboard
          </Link>
        )}
        {auth?.role === 'TEACHER' && (
          <Link
            to="/teacher"
            className={`nav-link ${location.pathname === '/teacher' ? 'active' : ''}`}
          >
            Teacher Dashboard
          </Link>
        )}
        {auth?.role === 'STUDENT' && (
          <>
            <Link
              to="/student/attendance"
              className={`nav-link ${location.pathname === '/student/attendance' ? 'active' : ''}`}
            >
              Mark Attendance
            </Link>
            <Link
              to="/student/enroll"
              className={`nav-link ${location.pathname === '/student/enroll' ? 'active' : ''}`}
            >
              Biometric Enroll
            </Link>
            <Link
              to="/student/history"
              className={`nav-link ${location.pathname === '/student/history' ? 'active' : ''}`}
            >
              My Attendance
            </Link>
          </>
        )}
        <ThemeToggle theme={theme} onToggle={onToggleTheme} />
        {auth && (
          <>
            <span className="nav-user">
              {auth.name} ({auth.role})
            </span>
            <button type="button" className="btn btn-outline-light" onClick={handleLogout}>
              Logout
            </button>
          </>
        )}
      </nav>
    </header>
  );
}
