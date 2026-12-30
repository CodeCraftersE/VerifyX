import { useState } from 'react';
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { getAuth } from './auth';
import Navbar, { ThemeToggle, useTheme } from './components/Navbar';
import AdminDashboard from './pages/AdminDashboard';
import AuthPage from './pages/AuthPage';
import StudentAttendancePage from './pages/StudentAttendancePage';
import StudentEnrollPage from './pages/StudentEnrollPage';
import StudentHistoryPage from './pages/StudentHistoryPage';
import TeacherDashboard from './pages/TeacherDashboard';

export default function App() {
  const [auth, setAuth] = useState(() => getAuth());
  const { theme, toggleTheme } = useTheme();

  const defaultRoute = !auth
    ? '/login'
    : auth.role === 'ADMIN'
      ? '/admin'
      : auth.role === 'TEACHER'
        ? '/teacher'
        : '/student/attendance';

  return (
    <BrowserRouter>
      {auth && (
        <Navbar
          auth={auth}
          onLogout={setAuth}
          theme={theme}
          onToggleTheme={toggleTheme}
        />
      )}
      <Routes>
        <Route
          path="/login"
          element={<AuthPage onAuth={setAuth} theme={theme} onToggleTheme={toggleTheme} />}
        />
        <Route
          path="/admin"
          element={auth?.role === 'ADMIN' ? <AdminDashboard /> : <Navigate to={defaultRoute} replace />}
        />
        <Route
          path="/teacher"
          element={auth?.role === 'TEACHER' ? <TeacherDashboard theme={theme} /> : <Navigate to={defaultRoute} replace />}
        />
        <Route
          path="/student/enroll"
          element={auth?.role === 'STUDENT' ? <StudentEnrollPage /> : <Navigate to={defaultRoute} replace />}
        />
        <Route
          path="/student/attendance"
          element={auth?.role === 'STUDENT' ? <StudentAttendancePage /> : <Navigate to={defaultRoute} replace />}
        />
        <Route
          path="/student/history"
          element={auth?.role === 'STUDENT' ? <StudentHistoryPage /> : <Navigate to={defaultRoute} replace />}
        />
        <Route path="*" element={<Navigate to={defaultRoute} replace />} />
      </Routes>
    </BrowserRouter>
  );
}
