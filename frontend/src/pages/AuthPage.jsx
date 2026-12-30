import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { apiJson } from '../api';
import { getDeviceId, setAuth } from '../auth';
import heroDark from '../assets/hero-dark.jpg';
import heroLight from '../assets/hero-light.jpg';
import { BrandLogo, ThemeToggle } from '../components/Navbar';

export default function AuthPage({ onAuth, theme, onToggleTheme }) {
  const [modalOpen, setModalOpen] = useState(false);
  const [mode, setMode] = useState('login');
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [role, setRole] = useState('STUDENT');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const navigate = useNavigate();

  // Close modal with Escape key
  useEffect(() => {
    if (!modalOpen) return;
    function onKeyDown(e) {
      if (e.key === 'Escape') {
        setModalOpen(false);
      }
    }
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [modalOpen]);

  function openRoleModal(selectedRole) {
    setMode('register');
    setRole(selectedRole);
    setError('');
    setModalOpen(true);
  }

  function openLoginModal() {
    setMode('login');
    setError('');
    setModalOpen(true);
  }

  function closeModal() {
    setModalOpen(false);
    setError('');
  }

  async function handleSubmit(e) {
    e.preventDefault();
    setError('');
    setLoading(true);
    try {
      const deviceId = getDeviceId();
      const payload =
        mode === 'register'
          ? { name, email, password, role, deviceId }
          : { email, password, deviceId };
      const endpoint = mode === 'register' ? '/api/auth/register' : '/api/auth/login';
      const data = await apiJson(endpoint, {
        method: 'POST',
        body: JSON.stringify(payload),
      });

      setAuth(data);
      onAuth(data);

      if (data.role === 'ADMIN') {
        navigate('/admin');
      } else if (data.role === 'TEACHER') {
        navigate('/teacher');
      } else {
        navigate('/student/attendance');
      }
    } catch (err) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  }

  return (
    <div className="auth-shell auth-shell-full">
      {/* Floating pill header (TestMeMan style) */}
      <header className="navbar auth-navbar">
        <div className="brand">
          <BrandLogo />
        </div>
        <div className="nav-links">
          <span className="auth-nav-pill">Dynamic QR</span>
          <span className="auth-nav-pill">GPS Geofence</span>
          <span className="auth-nav-pill">Face + Voice</span>
          <ThemeToggle theme={theme} onToggle={onToggleTheme} />
          <button type="button" className="btn btn-primary" onClick={openLoginModal}>
            Sign in
          </button>
        </div>
      </header>

      {/* Full-viewport Split Editorial Hero */}
      <section className={`hero-section hero-full ${modalOpen ? 'hero-blurred' : ''}`}>
        <div className="hero-orbit hero-orbit-1" aria-hidden="true" />
        <div className="hero-orbit hero-orbit-2" aria-hidden="true" />

        <div className="hero-copy">
          <h1 className="hero-title">
            Mark attendance,
            <br />
            <span className="hero-highlight">not proxies.</span>
          </h1>
          <p className="hero-desc">
            Rotating QR codes, Haversine GPS geofencing, directional face liveness,
            and live voice challenges — verified in seconds for real classrooms.
          </p>

          <div className="hero-actions">
            <button
              type="button"
              className="hero-cta hero-cta-primary"
              onClick={() => openRoleModal('STUDENT')}
            >
              <span>I&apos;m a student</span>
              <span className="hero-cta-arrow hero-cta-arrow-yellow" aria-hidden="true">→</span>
            </button>
            <button
              type="button"
              className="hero-cta hero-cta-secondary"
              onClick={() => openRoleModal('TEACHER')}
            >
              <span>I&apos;m a teacher</span>
              <span className="hero-cta-arrow hero-cta-arrow-light" aria-hidden="true">→</span>
            </button>
          </div>
        </div>

        <div className="hero-visual">
          <img
            src={theme === 'light' ? heroLight : heroDark}
            alt="3D student scanning a QR code with face and voice verification"
            className="hero-img"
          />
        </div>
      </section>

      {/* Pop-up Auth Modal with Blurred Backdrop */}
      {modalOpen && (
        <div
          className="auth-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label={mode === 'login' ? 'Sign in' : 'Create account'}
          onClick={closeModal}
        >
          <div
            className="card auth-modal-card"
            onClick={(e) => e.stopPropagation()}
          >
            <button
              type="button"
              className="modal-close-btn"
              onClick={closeModal}
              aria-label="Close modal"
              title="Close"
            >
              ×
            </button>

            <div className="btn-row" style={{ marginBottom: '0.25rem', paddingRight: '2.2rem' }}>
              <h2 style={{ marginBottom: 0 }}>
                {mode === 'login' ? 'Welcome back' : 'Create your account'}
              </h2>
              <span className="badge badge-info">
                {mode === 'login' ? 'JWT Secured' : role}
              </span>
            </div>
            <p className="subtitle">
              {mode === 'login'
                ? 'Sign in with your college email to continue.'
                : 'Student accounts bind to your current device for anti-proxy security.'}
            </p>

            <div className="tabs">
              <button
                type="button"
                className={`tab-btn ${mode === 'login' ? 'active' : ''}`}
                onClick={() => {
                  setMode('login');
                  setError('');
                }}
              >
                Login
              </button>
              <button
                type="button"
                className={`tab-btn ${mode === 'register' ? 'active' : ''}`}
                onClick={() => {
                  setMode('register');
                  setError('');
                }}
              >
                Register
              </button>
            </div>

            {error && <div className="alert alert-error">{error}</div>}

            <form onSubmit={handleSubmit}>
              {mode === 'register' && (
                <div className="form-group">
                  <label htmlFor="name">Full Name</label>
                  <input
                    id="name"
                    value={name}
                    onChange={(e) => setName(e.target.value)}
                    placeholder="e.g. Asha Verma"
                    required
                  />
                </div>
              )}

              <div className="form-group">
                <label htmlFor="email">Email</label>
                <input
                  id="email"
                  type="email"
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  placeholder="name@college.edu"
                  required
                />
              </div>

              <div className="form-group">
                <label htmlFor="password">Password</label>
                <input
                  id="password"
                  type="password"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  placeholder="At least 6 characters"
                  minLength={6}
                  required
                />
              </div>

              {mode === 'register' && (
                <div className="form-group">
                  <label htmlFor="role">Role</label>
                  <select id="role" value={role} onChange={(e) => setRole(e.target.value)}>
                    <option value="STUDENT">Student</option>
                    <option value="TEACHER">Teacher</option>
                  </select>
                </div>
              )}

              <button
                type="submit"
                className="btn btn-primary"
                style={{ width: '100%', padding: '0.78rem 1rem', fontSize: '0.95rem' }}
                disabled={loading}
              >
                {loading ? 'Please wait...' : mode === 'login' ? 'Sign In' : 'Create Account'}
              </button>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}
