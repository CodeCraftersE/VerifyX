import { useEffect, useState } from 'react';
import { apiJson, apiUrl } from '../api';
import { getAuth } from '../auth';

function AuthMediaPreview({ url, modality, label }) {
  const [objectUrl, setObjectUrl] = useState('');
  const [error, setError] = useState('');

  useEffect(() => {
    let active = true;
    let created = '';
    setError('');
    setObjectUrl('');

    async function load() {
      try {
        const auth = getAuth();
        const resp = await fetch(apiUrl(url), {
          headers: auth?.token ? { Authorization: `Bearer ${auth.token}` } : {},
        });
        if (!resp.ok) {
          throw new Error(resp.status === 404 ? 'No saved preview yet (enrolled before preview storage was enabled).' : `Failed to load media (${resp.status})`);
        }
        const blob = await resp.blob();
        created = URL.createObjectURL(blob);
        if (active) setObjectUrl(created);
      } catch (err) {
        if (active) setError(err.message);
      }
    }

    load();
    return () => {
      active = false;
      if (created) URL.revokeObjectURL(created);
    };
  }, [url]);

  return (
    <div>
      <div className="muted" style={{ fontWeight: 600, marginBottom: '0.35rem' }}>{label}</div>
      {error ? (
        <div className="alert alert-warning" style={{ fontSize: '0.84rem' }}>{error}</div>
      ) : !objectUrl ? (
        <div className="media-box" style={{ minHeight: '160px' }}>
          <div className="media-placeholder">Loading preview...</div>
        </div>
      ) : modality === 'VOICE' ? (
        <audio controls src={objectUrl} style={{ width: '100%' }}>
          Audio preview unavailable.
        </audio>
      ) : (
        <div className="media-box" style={{ minHeight: '200px' }}>
          <img src={objectUrl} alt={label} />
        </div>
      )}
    </div>
  );
}

function downloadCsv(filename, header, rows) {
  const esc = (v) => `"${String(v ?? '').replace(/"/g, '""')}"`;
  const csv = [header.map(esc).join(','), ...rows.map((r) => r.map(esc).join(','))].join('\n');
  const blob = new Blob([csv], { type: 'text/csv;charset=utf-8;' });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  a.click();
  URL.revokeObjectURL(url);
}

export default function AdminDashboard() {
  const [tab, setTab] = useState('overview');
  const [overview, setOverview] = useState(null);
  const [users, setUsers] = useState([]);
  const [sessions, setSessions] = useState([]);
  const [attendance, setAttendance] = useState([]);
  const [failures, setFailures] = useState([]);
  const [bioRequests, setBioRequests] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [info, setInfo] = useState('');

  // Create user state
  const [newUser, setNewUser] = useState({ name: '', email: '', password: '', role: 'TEACHER' });
  const [userSearch, setUserSearch] = useState('');

  // Edit modals (inline edit state)
  const [editingUser, setEditingUser] = useState(null);
  const [editingSession, setEditingSession] = useState(null);
  const [editingAttendance, setEditingAttendance] = useState(null);
  const [comparingRequest, setComparingRequest] = useState(null);

  async function loadAll() {
    setError('');
    setLoading(true);
    try {
      const [ov, u, s, a, f, br] = await Promise.all([
        apiJson('/api/admin/overview'),
        apiJson('/api/admin/users'),
        apiJson('/api/admin/sessions'),
        apiJson('/api/admin/attendance'),
        apiJson('/api/admin/failed-attempts'),
        apiJson('/api/admin/biometric-requests'),
      ]);
      setOverview(ov);
      setUsers(u);
      setSessions(s);
      setAttendance(a);
      setFailures(f);
      setBioRequests(br);
    } catch (err) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    loadAll();
  }, []);

  function flash(msg) {
    setInfo(msg);
    setError('');
  }

  // ---- User Actions ----
  async function handleCreateUser(e) {
    e.preventDefault();
    try {
      const created = await apiJson('/api/admin/users', {
        method: 'POST',
        body: JSON.stringify(newUser),
      });
      setNewUser({ name: '', email: '', password: '', role: 'TEACHER' });
      flash(`Created ${created.role} account: ${created.email}`);
      loadAll();
    } catch (err) {
      setError(err.message);
    }
  }

  async function handleSaveUser(e) {
    e.preventDefault();
    try {
      await apiJson(`/api/admin/users/${editingUser.id}`, {
        method: 'PUT',
        body: JSON.stringify({
          name: editingUser.name,
          email: editingUser.email,
          role: editingUser.role,
          newPassword: editingUser.newPassword || null,
        }),
      });
      setEditingUser(null);
      flash('User updated.');
      loadAll();
    } catch (err) {
      setError(err.message);
    }
  }

  async function handleResetBiometrics(user, modality = 'all') {
    if (!window.confirm(`Reset ${modality} biometrics for ${user.name}?`)) return;
    try {
      await apiJson(`/api/admin/users/${user.id}/reset-biometrics?modality=${modality}`, {
        method: 'POST',
      });
      flash(`Reset ${modality} biometrics for ${user.name}.`);
      loadAll();
    } catch (err) {
      setError(err.message);
    }
  }

  async function handleResetDevice(user) {
    if (!window.confirm(`Unbind the registered device for ${user.name}? They will be able to log in from a new phone.`)) return;
    try {
      await apiJson(`/api/admin/users/${user.id}/reset-device`, { method: 'POST' });
      flash(`Reset device binding for ${user.name}.`);
      loadAll();
    } catch (err) {
      setError(err.message);
    }
  }

  async function handleDeleteUser(user) {
    if (!window.confirm(`Delete user ${user.name} (${user.email}) and their attendance records?`)) return;
    try {
      await apiJson(`/api/admin/users/${user.id}`, { method: 'DELETE' });
      flash(`Deleted user ${user.email}.`);
      loadAll();
    } catch (err) {
      setError(err.message);
    }
  }

  // ---- Session Actions ----
  async function handleSaveSession(e) {
    e.preventDefault();
    try {
      await apiJson(`/api/admin/sessions/${editingSession.id}`, {
        method: 'PUT',
        body: JSON.stringify({
          subject: editingSession.subject,
          teacherLat: Number(editingSession.teacherLat),
          teacherLng: Number(editingSession.teacherLng),
          radiusMeters: Number(editingSession.radiusMeters),
          lateAfterMinutes: Number(editingSession.lateAfterMinutes),
          active: Boolean(editingSession.active),
        }),
      });
      setEditingSession(null);
      flash(`Session #${editingSession.id} updated.`);
      loadAll();
    } catch (err) {
      setError(err.message);
    }
  }

  async function handleDeleteSession(s) {
    if (!window.confirm(`Delete Session #${s.id} (${s.subject}) and all its attendance/audit rows?`)) return;
    try {
      await apiJson(`/api/admin/sessions/${s.id}`, { method: 'DELETE' });
      flash(`Deleted Session #${s.id}.`);
      loadAll();
    } catch (err) {
      setError(err.message);
    }
  }

  // ---- Attendance Actions ----
  async function handleSaveAttendance(e) {
    e.preventDefault();
    try {
      await apiJson(`/api/admin/attendance/${editingAttendance.id}`, {
        method: 'PUT',
        body: JSON.stringify({
          status: editingAttendance.status,
          distanceMeters:
            editingAttendance.distanceMeters === '' || editingAttendance.distanceMeters == null
              ? null
              : Number(editingAttendance.distanceMeters),
          faceScore:
            editingAttendance.faceScore === '' || editingAttendance.faceScore == null
              ? null
              : Number(editingAttendance.faceScore),
          voiceScore:
            editingAttendance.voiceScore === '' || editingAttendance.voiceScore == null
              ? null
              : Number(editingAttendance.voiceScore),
          manualOverride: Boolean(editingAttendance.manualOverride),
          overrideReason: editingAttendance.overrideReason || null,
        }),
      });
      setEditingAttendance(null);
      flash(`Attendance #${editingAttendance.id} updated.`);
      loadAll();
    } catch (err) {
      setError(err.message);
    }
  }

  async function handleDeleteAttendance(a) {
    if (!window.confirm(`Delete attendance #${a.id} for ${a.studentName}?`)) return;
    try {
      await apiJson(`/api/admin/attendance/${a.id}`, { method: 'DELETE' });
      flash(`Deleted attendance #${a.id}.`);
      loadAll();
    } catch (err) {
      setError(err.message);
    }
  }

  // ---- Failed Attempt Actions ----
  async function handleDeleteFailure(f) {
    try {
      await apiJson(`/api/admin/failed-attempts/${f.attemptId}`, { method: 'DELETE' });
      flash(`Deleted failed attempt #${f.attemptId}.`);
      loadAll();
    } catch (err) {
      setError(err.message);
    }
  }

  // ---- Biometric Update Request Actions ----
  async function handleReviewBioRequest(req, action) {
    const label = action === 'approve' ? 'APPROVE and REPLACE existing' : 'REJECT';
    const note = window.prompt(`Optional admin note to ${label} ${req.modality} for ${req.studentName}:`, '');
    if (note === null) return;
    try {
      await apiJson(`/api/admin/biometric-requests/${req.id}/${action}`, {
        method: 'POST',
        body: JSON.stringify({ adminNote: note }),
      });
      flash(
        action === 'approve'
          ? `Approved ${req.modality} update for ${req.studentName}. Previous embedding replaced.`
          : `Rejected ${req.modality} update for ${req.studentName}. Previous embedding kept.`
      );
      loadAll();
    } catch (err) {
      setError(err.message);
    }
  }

  // ---- CSV Exports ----
  function exportOverviewCsv() {
    if (!overview?.bySubject?.length) return;
    downloadCsv(
      'department-report.csv',
      ['Subject', 'Sessions', 'Present', 'Late', 'Total Marked', 'Failed Attempts', 'Avg Attendance (%)'],
      overview.bySubject.map((r) => [
        r.subject,
        r.sessionCount,
        r.presentCount,
        r.lateCount,
        r.totalMarked,
        r.failedAttempts,
        r.averageAttendanceRate,
      ])
    );
  }

  function exportAttendanceCsv() {
    downloadCsv(
      'all-attendance-records.csv',
      ['ID', 'Session ID', 'Subject', 'Student', 'Email', 'Status', 'Distance (m)', 'Face Score', 'Voice Score', 'Manual Override', 'Override Reason', 'Marked At'],
      attendance.map((a) => [
        a.id,
        a.sessionId,
        a.subject,
        a.studentName,
        a.studentEmail,
        a.status,
        a.distanceMeters ?? '',
        a.faceScore ?? '',
        a.voiceScore ?? '',
        a.manualOverride ? 'YES' : 'NO',
        a.overrideReason ?? '',
        a.markedAt ?? '',
      ])
    );
  }

  function exportFailuresCsv() {
    downloadCsv(
      'all-failed-attempts.csv',
      ['ID', 'Session ID', 'Student', 'Email', 'Stage', 'Reason', 'Distance (m)', 'Face Score', 'Voice Score', 'Attempted At'],
      failures.map((f) => [
        f.attemptId,
        f.sessionId ?? '',
        f.studentName,
        f.studentEmail,
        f.stage,
        f.reason,
        f.distanceMeters ?? '',
        f.faceScore ?? '',
        f.voiceScore ?? '',
        f.attemptedAt ?? '',
      ])
    );
  }

  const filteredUsers = users.filter((u) => {
    const q = userSearch.trim().toLowerCase();
    if (!q) return true;
    return (
      u.name.toLowerCase().includes(q) ||
      u.email.toLowerCase().includes(q) ||
      u.role.toLowerCase().includes(q)
    );
  });

  const auth = getAuth();
  const adminFirstName = auth?.name ? auth.name.split(' ')[0] : 'Director';
  const pendingBioCount = bioRequests.filter((r) => r.status === 'PENDING').length;

  return (
    <div className="container admin-workspace">
      {/* Executive Command Header */}
      <div className="admin-hero">
        <div className="admin-hero-copy">
          <p className="admin-eyebrow">SOVEREIGN CONTROL · SINGLE ADMIN</p>
          <h1 className="admin-title">
            Command, <span className="hero-highlight">{adminFirstName}.</span>
          </h1>
          <p className="admin-sub">
            Total authority over users, biometric approvals, sessions, attendance records, and security audits.
          </p>
        </div>

        <div className="admin-hero-right">
          <div className="admin-crest" aria-hidden="true">
            <span className="admin-crest-ripple" />
            <span className="admin-crest-ring" />
            <span className="admin-crest-core">
              <span>V</span>
              <span className="admin-crest-x">x</span>
            </span>
          </div>
          <button
            type="button"
            className="hero-cta hero-cta-primary"
            onClick={loadAll}
            disabled={loading}
          >
            <span>{loading ? 'Syncing...' : 'Refresh All'}</span>
            <span className="hero-cta-arrow hero-cta-arrow-yellow" aria-hidden="true">↻</span>
          </button>
        </div>
      </div>

      {/* Unified Segmented Pill Navigation */}
      <div className="admin-tab-shell">
        <div className="monitor-tabs admin-monitor-tabs" role="tablist" aria-label="Admin sections">
          {[
            ['overview', 'Overview & Reports'],
            ['bio-requests', `Bio Requests (${pendingBioCount} pending)`],
            ['users', `Users (${users.length})`],
            ['sessions', `Sessions (${sessions.length})`],
            ['attendance', `Attendance (${attendance.length})`],
            ['failures', `Failed Attempts (${failures.length})`],
          ].map(([key, label]) => (
            <button
              key={key}
              type="button"
              role="tab"
              aria-selected={tab === key}
              className={`monitor-tab ${tab === key ? 'active' : ''}`}
              onClick={() => setTab(key)}
            >
              {label}
            </button>
          ))}
        </div>
      </div>

      {error && <div className="alert alert-error">{error}</div>}
      {info && <div className="alert alert-success">{info}</div>}

      {/* ---- TAB 1: OVERVIEW ---- */}
      {tab === 'overview' && overview && (
        <>
          <div className="card admin-card-royal">
            <div className="btn-row" style={{ justifyContent: 'space-between', marginBottom: '0.85rem' }}>
              <div>
                <h2 style={{ marginBottom: '0.15rem' }}>Department Overview</h2>
                <span className="muted">Live executive snapshot across all classes</span>
              </div>
              <button
                type="button"
                className="btn btn-secondary"
                onClick={exportOverviewCsv}
                disabled={!overview.bySubject?.length}
              >
                Export Department CSV
              </button>
            </div>
            <div className="admin-kpi-grid">
              <div className="admin-kpi-card">
                <div className="label">Total Users</div>
                <div className="val">{overview.totalUsers}</div>
                <div className="muted">{overview.totalStudents} students · {overview.totalTeachers} teachers · {overview.totalAdmins} admin</div>
              </div>
              <div className="admin-kpi-card">
                <div className="label">Class Sessions</div>
                <div className="val">{overview.totalSessions}</div>
                <div className="muted">{overview.activeSessions} currently active</div>
              </div>
              <div className="admin-kpi-card admin-kpi-gold">
                <div className="label">Attendance Rate</div>
                <div className="val">{overview.overallAttendanceRate.toFixed(1)}%</div>
                <div className="muted">{overview.presentCount} present · {overview.lateCount} late</div>
              </div>
              <div className="admin-kpi-card">
                <div className="label">Flagged Attempts</div>
                <div className="val" style={{ color: 'var(--danger)' }}>{overview.totalFailedAttempts}</div>
                <div className="muted">{pendingBioCount} bio updates pending</div>
              </div>
            </div>
          </div>

          <div className="card">
            <h2>Subject-Wise Report</h2>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Subject</th>
                    <th>Sessions</th>
                    <th>Present</th>
                    <th>Late</th>
                    <th>Total Marked</th>
                    <th>Failed Attempts</th>
                    <th>Avg Attendance %</th>
                  </tr>
                </thead>
                <tbody>
                  {overview.bySubject.length === 0 ? (
                    <tr><td colSpan={7} className="muted" style={{ textAlign: 'center' }}>No sessions recorded yet.</td></tr>
                  ) : (
                    overview.bySubject.map((r) => (
                      <tr key={r.subject}>
                        <td><strong>{r.subject}</strong></td>
                        <td>{r.sessionCount}</td>
                        <td>{r.presentCount}</td>
                        <td>{r.lateCount}</td>
                        <td>{r.totalMarked}</td>
                        <td>{r.failedAttempts}</td>
                        <td><strong>{r.averageAttendanceRate.toFixed(1)}%</strong></td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </>
      )}

      {/* ---- TAB: BIOMETRIC UPDATE REQUESTS ---- */}
      {tab === 'bio-requests' && (
        <>
          {comparingRequest && (
            <div className="card" style={{ borderColor: 'var(--accent)' }}>
              <div className="btn-row" style={{ justifyContent: 'space-between', marginBottom: '0.75rem' }}>
                <div>
                  <h2 style={{ marginBottom: '0.15rem' }}>
                    Compare {comparingRequest.modality} Update — {comparingRequest.studentName}
                  </h2>
                  <span className="muted">
                    Reason: <strong>{comparingRequest.reason}</strong> · Similarity vs Old:{' '}
                    <strong>
                      {comparingRequest.similarityToExisting != null
                        ? comparingRequest.similarityToExisting.toFixed(4)
                        : 'N/A'}
                    </strong>
                  </span>
                </div>
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={() => setComparingRequest(null)}
                >
                  Close
                </button>
              </div>

              <div className="grid-2">
                <AuthMediaPreview
                  url={`/api/admin/users/${comparingRequest.studentId}/media/${comparingRequest.modality.toLowerCase()}`}
                  modality={comparingRequest.modality}
                  label={`Current (Old) ${comparingRequest.modality}`}
                />
                <AuthMediaPreview
                  url={`/api/admin/biometric-requests/${comparingRequest.id}/media`}
                  modality={comparingRequest.modality}
                  label={`Requested (New) ${comparingRequest.modality}`}
                />
              </div>

              {comparingRequest.status === 'PENDING' && (
                <div className="btn-row" style={{ marginTop: '1rem' }}>
                  <button
                    type="button"
                    className="btn btn-primary"
                    onClick={async () => {
                      await handleReviewBioRequest(comparingRequest, 'approve');
                      setComparingRequest(null);
                    }}
                  >
                    Approve &amp; Replace Old Data
                  </button>
                  <button
                    type="button"
                    className="btn btn-danger"
                    onClick={async () => {
                      await handleReviewBioRequest(comparingRequest, 'reject');
                      setComparingRequest(null);
                    }}
                  >
                    Reject (Keep Old Data)
                  </button>
                </div>
              )}
            </div>
          )}

          <div className="card">
            <h2>Biometric Update Requests</h2>
            <p className="subtitle">
              Click <strong>Compare</strong> to view/listen to the old vs. new submission side by side before approving.{' '}
              <em>(Preview media is AES-256-GCM encrypted at rest and pending files auto-delete after 30 days.)</em>
            </p>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>ID</th>
                    <th>Student</th>
                    <th>Modality</th>
                    <th>Similarity vs Old</th>
                    <th>Reason</th>
                    <th>Status</th>
                    <th>Admin Note</th>
                    <th>Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {bioRequests.length === 0 ? (
                    <tr>
                      <td colSpan={8} className="muted" style={{ textAlign: 'center', padding: '1.25rem' }}>
                        No biometric update requests yet.
                      </td>
                    </tr>
                  ) : (
                    bioRequests.map((r) => (
                      <tr key={r.id}>
                        <td>#{r.id}</td>
                        <td>
                          {r.studentName}
                          <div className="muted" style={{ fontSize: '0.78rem' }}>{r.studentEmail}</div>
                        </td>
                        <td><span className="badge badge-info">{r.modality}</span></td>
                        <td>
                          {r.similarityToExisting != null ? (
                            <strong>{r.similarityToExisting.toFixed(4)}</strong>
                          ) : (
                            '-'
                          )}
                        </td>
                        <td>{r.reason}</td>
                        <td>
                          <span
                            className={`badge ${
                              r.status === 'APPROVED'
                                ? 'badge-success'
                                : r.status === 'REJECTED'
                                  ? 'badge-danger'
                                  : 'badge-warning'
                            }`}
                          >
                            {r.status}
                          </span>
                        </td>
                        <td>{r.adminNote || '-'}</td>
                        <td>
                          <div className="btn-row">
                            <button
                              type="button"
                              className="btn btn-secondary"
                              onClick={() => setComparingRequest(r)}
                            >
                              Compare
                            </button>
                            {r.status === 'PENDING' && (
                              <>
                                <button
                                  type="button"
                                  className="btn btn-primary"
                                  onClick={() => handleReviewBioRequest(r, 'approve')}
                                >
                                  Approve
                                </button>
                                <button
                                  type="button"
                                  className="btn btn-danger"
                                  onClick={() => handleReviewBioRequest(r, 'reject')}
                                >
                                  Reject
                                </button>
                              </>
                            )}
                          </div>
                        </td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </>
      )}

      {/* ---- TAB 2: USERS ---- */}
      {tab === 'users' && (
        <>
          <div className="card">
            <h2>Create User / Teacher / Admin</h2>
            <form onSubmit={handleCreateUser} className="grid-2" style={{ alignItems: 'end' }}>
              <div className="form-group" style={{ marginBottom: 0 }}>
                <label>Full Name</label>
                <input required value={newUser.name} onChange={(e) => setNewUser({ ...newUser, name: e.target.value })} />
              </div>
              <div className="form-group" style={{ marginBottom: 0 }}>
                <label>Email</label>
                <input type="email" required value={newUser.email} onChange={(e) => setNewUser({ ...newUser, email: e.target.value })} />
              </div>
              <div className="form-group" style={{ marginBottom: 0 }}>
                <label>Password (min 6 chars)</label>
                <input type="password" minLength={6} required value={newUser.password} onChange={(e) => setNewUser({ ...newUser, password: e.target.value })} />
              </div>
              <div className="btn-row" style={{ alignItems: 'end' }}>
                <div className="form-group" style={{ marginBottom: 0, flex: 1 }}>
                  <label>Role</label>
                  <select value={newUser.role} onChange={(e) => setNewUser({ ...newUser, role: e.target.value })}>
                    <option value="STUDENT">STUDENT</option>
                    <option value="TEACHER">TEACHER</option>
                  </select>
                </div>
                <button type="submit" className="btn btn-primary">Create</button>
              </div>
            </form>
          </div>

          {editingUser && (
            <div className="card" style={{ borderColor: 'var(--accent)' }}>
              <h2>Edit User #{editingUser.id}</h2>
              <form onSubmit={handleSaveUser} className="grid-2">
                <div className="form-group">
                  <label>Name</label>
                  <input required value={editingUser.name} onChange={(e) => setEditingUser({ ...editingUser, name: e.target.value })} />
                </div>
                <div className="form-group">
                  <label>Email</label>
                  <input type="email" required value={editingUser.email} onChange={(e) => setEditingUser({ ...editingUser, email: e.target.value })} />
                </div>
                <div className="form-group">
                  <label>Role</label>
                  <select
                    value={editingUser.role}
                    disabled={editingUser.role === 'ADMIN'}
                    onChange={(e) => setEditingUser({ ...editingUser, role: e.target.value })}
                  >
                    <option value="STUDENT">STUDENT</option>
                    <option value="TEACHER">TEACHER</option>
                    {editingUser.role === 'ADMIN' && <option value="ADMIN">ADMIN</option>}
                  </select>
                </div>
                <div className="form-group">
                  <label>New Password (leave blank to keep current)</label>
                  <input type="password" value={editingUser.newPassword || ''} onChange={(e) => setEditingUser({ ...editingUser, newPassword: e.target.value })} />
                </div>
                <div className="btn-row">
                  <button type="submit" className="btn btn-primary">Save User</button>
                  <button type="button" className="btn btn-secondary" onClick={() => setEditingUser(null)}>Cancel</button>
                </div>
              </form>
            </div>
          )}

          <div className="card">
            <div className="btn-row" style={{ justifyContent: 'space-between', marginBottom: '0.75rem' }}>
              <h2 style={{ marginBottom: 0 }}>All Users</h2>
              <input
                style={{ maxWidth: '280px' }}
                placeholder="Search name, email, or role..."
                value={userSearch}
                onChange={(e) => setUserSearch(e.target.value)}
              />
            </div>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>ID</th>
                    <th>Name</th>
                    <th>Email</th>
                    <th>Role</th>
                    <th>Face</th>
                    <th>Voice</th>
                    <th>Device</th>
                    <th>Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {filteredUsers.map((u) => (
                    <tr key={u.id}>
                      <td>#{u.id}</td>
                      <td>{u.name}</td>
                      <td>{u.email}</td>
                      <td><span className="badge badge-info">{u.role}</span></td>
                      <td><span className={`badge ${u.faceEnrolled ? 'badge-success' : 'badge-danger'}`}>{u.faceEnrolled ? 'YES' : 'NO'}</span></td>
                      <td><span className={`badge ${u.voiceEnrolled ? 'badge-success' : 'badge-danger'}`}>{u.voiceEnrolled ? 'YES' : 'NO'}</span></td>
                      <td><span className={`badge ${u.deviceBound ? 'badge-warning' : 'badge-info'}`}>{u.deviceBound ? 'BOUND' : 'OPEN'}</span></td>
                      <td>
                        <div className="btn-row">
                          <button type="button" className="btn btn-secondary" onClick={() => setEditingUser({ ...u, newPassword: '' })}>Edit</button>
                          <button type="button" className="btn btn-secondary" onClick={() => handleResetBiometrics(u, 'all')}>Reset Bio</button>
                          {u.deviceBound && (
                            <button type="button" className="btn btn-secondary" onClick={() => handleResetDevice(u)}>Reset Device</button>
                          )}
                          <button type="button" className="btn btn-danger" onClick={() => handleDeleteUser(u)}>Delete</button>
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        </>
      )}

      {/* ---- TAB 3: SESSIONS ---- */}
      {tab === 'sessions' && (
        <>
          {editingSession && (
            <div className="card" style={{ borderColor: 'var(--accent)' }}>
              <h2>Edit Session #{editingSession.id}</h2>
              <form onSubmit={handleSaveSession} className="grid-2">
                <div className="form-group">
                  <label>Subject</label>
                  <input required value={editingSession.subject} onChange={(e) => setEditingSession({ ...editingSession, subject: e.target.value })} />
                </div>
                <div className="form-group">
                  <label>Radius (meters)</label>
                  <input type="number" step="0.1" required value={editingSession.radiusMeters} onChange={(e) => setEditingSession({ ...editingSession, radiusMeters: e.target.value })} />
                </div>
                <div className="form-group">
                  <label>Teacher Lat</label>
                  <input type="number" step="any" required value={editingSession.teacherLat} onChange={(e) => setEditingSession({ ...editingSession, teacherLat: e.target.value })} />
                </div>
                <div className="form-group">
                  <label>Teacher Lng</label>
                  <input type="number" step="any" required value={editingSession.teacherLng} onChange={(e) => setEditingSession({ ...editingSession, teacherLng: e.target.value })} />
                </div>
                <div className="form-group">
                  <label>Late After (minutes)</label>
                  <input type="number" required value={editingSession.lateAfterMinutes} onChange={(e) => setEditingSession({ ...editingSession, lateAfterMinutes: e.target.value })} />
                </div>
                <div className="form-group">
                  <label>Active</label>
                  <select value={String(editingSession.active)} onChange={(e) => setEditingSession({ ...editingSession, active: e.target.value === 'true' })}>
                    <option value="true">ACTIVE</option>
                    <option value="false">ENDED</option>
                  </select>
                </div>
                <div className="btn-row">
                  <button type="submit" className="btn btn-primary">Save Session</button>
                  <button type="button" className="btn btn-secondary" onClick={() => setEditingSession(null)}>Cancel</button>
                </div>
              </form>
            </div>
          )}

          <div className="card">
            <h2>All Class Sessions</h2>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>ID</th>
                    <th>Subject</th>
                    <th>Teacher</th>
                    <th>Radius / Late</th>
                    <th>Status</th>
                    <th>Marked / Failed</th>
                    <th>Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {sessions.map((s) => (
                    <tr key={s.id}>
                      <td>#{s.id}</td>
                      <td>{s.subject}</td>
                      <td>{s.teacherName}</td>
                      <td>{s.radiusMeters}m / {s.lateAfterMinutes}m</td>
                      <td><span className={`badge ${s.active ? 'badge-success' : 'badge-danger'}`}>{s.active ? 'ACTIVE' : 'ENDED'}</span></td>
                      <td>{s.attendanceCount} / {s.failedCount}</td>
                      <td>
                        <div className="btn-row">
                          <button type="button" className="btn btn-secondary" onClick={() => setEditingSession({ ...s })}>Edit</button>
                          <button type="button" className="btn btn-danger" onClick={() => handleDeleteSession(s)}>Delete</button>
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        </>
      )}

      {/* ---- TAB 4: ATTENDANCE ---- */}
      {tab === 'attendance' && (
        <>
          {editingAttendance && (
            <div className="card" style={{ borderColor: 'var(--accent)' }}>
              <h2>Edit Attendance #{editingAttendance.id} ({editingAttendance.studentName})</h2>
              <form onSubmit={handleSaveAttendance} className="grid-2">
                <div className="form-group">
                  <label>Status</label>
                  <select value={editingAttendance.status} onChange={(e) => setEditingAttendance({ ...editingAttendance, status: e.target.value })}>
                    <option value="PRESENT">PRESENT</option>
                    <option value="LATE">LATE</option>
                    <option value="PENDING">PENDING</option>
                    <option value="REJECTED">REJECTED</option>
                  </select>
                </div>
                <div className="form-group">
                  <label>Distance (m)</label>
                  <input type="number" step="0.01" value={editingAttendance.distanceMeters ?? ''} onChange={(e) => setEditingAttendance({ ...editingAttendance, distanceMeters: e.target.value })} />
                </div>
                <div className="form-group">
                  <label>Face Score</label>
                  <input type="number" step="0.0001" value={editingAttendance.faceScore ?? ''} onChange={(e) => setEditingAttendance({ ...editingAttendance, faceScore: e.target.value })} />
                </div>
                <div className="form-group">
                  <label>Voice Score</label>
                  <input type="number" step="0.0001" value={editingAttendance.voiceScore ?? ''} onChange={(e) => setEditingAttendance({ ...editingAttendance, voiceScore: e.target.value })} />
                </div>
                <div className="form-group">
                  <label>Manual Override?</label>
                  <select value={String(editingAttendance.manualOverride)} onChange={(e) => setEditingAttendance({ ...editingAttendance, manualOverride: e.target.value === 'true' })}>
                    <option value="true">YES</option>
                    <option value="false">NO</option>
                  </select>
                </div>
                <div className="form-group">
                  <label>Override Reason</label>
                  <input value={editingAttendance.overrideReason || ''} onChange={(e) => setEditingAttendance({ ...editingAttendance, overrideReason: e.target.value })} />
                </div>
                <div className="btn-row">
                  <button type="submit" className="btn btn-primary">Save Attendance</button>
                  <button type="button" className="btn btn-secondary" onClick={() => setEditingAttendance(null)}>Cancel</button>
                </div>
              </form>
            </div>
          )}

          <div className="card">
            <div className="btn-row" style={{ justifyContent: 'space-between', marginBottom: '0.75rem' }}>
              <h2 style={{ marginBottom: 0 }}>All Attendance Records</h2>
              <button type="button" className="btn btn-secondary" onClick={exportAttendanceCsv} disabled={!attendance.length}>Export CSV</button>
            </div>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>ID</th>
                    <th>Subject</th>
                    <th>Student</th>
                    <th>Status</th>
                    <th>Dist / Face / Voice</th>
                    <th>Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {attendance.map((a) => (
                    <tr key={a.id}>
                      <td>#{a.id}</td>
                      <td>{a.subject} (#{a.sessionId})</td>
                      <td>{a.studentName}<div className="muted" style={{ fontSize: '0.78rem' }}>{a.studentEmail}</div></td>
                      <td>
                        <span className={`badge ${a.status === 'PRESENT' ? 'badge-success' : a.status === 'LATE' ? 'badge-warning' : 'badge-danger'}`}>{a.status}</span>
                        {a.manualOverride && <div className="muted" style={{ fontSize: '0.75rem' }}>Manual: {a.overrideReason}</div>}
                      </td>
                      <td>
                        {a.distanceMeters != null ? `${a.distanceMeters.toFixed(1)}m` : '-'} /{' '}
                        {a.faceScore != null ? a.faceScore.toFixed(3) : '-'} /{' '}
                        {a.voiceScore != null ? a.voiceScore.toFixed(3) : '-'}
                      </td>
                      <td>
                        <div className="btn-row">
                          <button type="button" className="btn btn-secondary" onClick={() => setEditingAttendance({ ...a })}>Edit</button>
                          <button type="button" className="btn btn-danger" onClick={() => handleDeleteAttendance(a)}>Delete</button>
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        </>
      )}

      {/* ---- TAB 5: FAILED ATTEMPTS ---- */}
      {tab === 'failures' && (
        <div className="card">
          <div className="btn-row" style={{ justifyContent: 'space-between', marginBottom: '0.75rem' }}>
            <h2 style={{ marginBottom: 0 }}>All Failed Attempts</h2>
            <button type="button" className="btn btn-secondary" onClick={exportFailuresCsv} disabled={!failures.length}>Export CSV</button>
          </div>
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>ID</th>
                  <th>Session</th>
                  <th>Student</th>
                  <th>Stage</th>
                  <th>Reason</th>
                  <th>Time</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {failures.map((f) => (
                  <tr key={f.attemptId}>
                    <td>#{f.attemptId}</td>
                    <td>{f.sessionId != null ? `#${f.sessionId}` : '-'}</td>
                    <td>{f.studentName}</td>
                    <td><span className="badge badge-danger">{f.stage}</span></td>
                    <td>{f.reason}</td>
                    <td>{f.attemptedAt ? new Date(f.attemptedAt).toLocaleString() : '-'}</td>
                    <td>
                      <button type="button" className="btn btn-danger" onClick={() => handleDeleteFailure(f)}>Delete</button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}
    </div>
  );
}
