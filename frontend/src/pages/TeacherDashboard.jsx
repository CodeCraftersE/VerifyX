import { useEffect, useRef, useState } from 'react';
import QRCode from 'qrcode';
import { apiJson, getCurrentPosition } from '../api';
import { getAuth } from '../auth';
import teacherBeaconDark from '../assets/teacher-beacon-dark.mp4';
import teacherBeaconLight from '../assets/teacher-beacon-light.mp4';

const QR_REFRESH_SECONDS = 30;

function TeacherBeacon3D({ theme }) {
  const src = theme === 'light' ? teacherBeaconLight : teacherBeaconDark;
  return (
    <div className="teacher-video-wrap" aria-hidden="true">
      <video
        key={src}
        src={src}
        autoPlay
        loop
        muted
        playsInline
        className="teacher-beacon-video"
      />
    </div>
  );
}

export default function TeacherDashboard({ theme = 'dark' }) {
  const auth = getAuth();
  const firstName = auth?.name ? auth.name.split(' ')[0] : 'Professor';

  const [subject, setSubject] = useState('AI Systems Lecture');
  const [radiusMeters, setRadiusMeters] = useState('30');
  const [lateAfterMinutes, setLateAfterMinutes] = useState('10');
  const [session, setSession] = useState(null);
  const [qrToken, setQrToken] = useState('');
  const [countdown, setCountdown] = useState(QR_REFRESH_SECONDS);
  const [rows, setRows] = useState([]);
  const [failedAttempts, setFailedAttempts] = useState([]);
  const [monitorTab, setMonitorTab] = useState('attendance'); // attendance | override | flagged
  const [manualEmail, setManualEmail] = useState('');
  const [manualStatus, setManualStatus] = useState('PRESENT');
  const [manualReason, setManualReason] = useState('');
  const [manualLoading, setManualLoading] = useState(false);
  const [loading, setLoading] = useState(false);
  const [copied, setCopied] = useState(false);
  const [error, setError] = useState('');
  const [info, setInfo] = useState('');
  const canvasRef = useRef(null);

  const lateCount = rows.filter((r) => r.status === 'LATE').length;
  const presentCount = rows.filter((r) => r.status === 'PRESENT').length;

  // Render QR token onto canvas whenever it updates
  useEffect(() => {
    if (qrToken && canvasRef.current) {
      QRCode.toCanvas(canvasRef.current, qrToken, { width: 210, margin: 1 }, () => {});
    }
  }, [qrToken]);

  // Poll rotating QR token every 30s (backend expires tokens after 35s)
  useEffect(() => {
    if (!session?.active) return;

    let cancelled = false;
    async function fetchQr() {
      try {
        const data = await apiJson(`/api/sessions/${session.id}/qr-token`);
        if (!cancelled) {
          setQrToken(data.qrToken);
          setCountdown(QR_REFRESH_SECONDS);
        }
      } catch (err) {
        if (!cancelled) setError(err.message);
      }
    }

    fetchQr();
    const refreshId = setInterval(fetchQr, QR_REFRESH_SECONDS * 1000);
    const tickId = setInterval(() => {
      setCountdown((prev) => (prev > 1 ? prev - 1 : QR_REFRESH_SECONDS));
    }, 1000);

    return () => {
      cancelled = true;
      clearInterval(refreshId);
      clearInterval(tickId);
    };
  }, [session?.id, session?.active]);

  // Poll live attendance & failed attempts tables every 5s
  useEffect(() => {
    if (!session?.id) return;

    let cancelled = false;
    async function fetchAttendanceAndAttempts() {
      try {
        const [attendanceData, failedData] = await Promise.all([
          apiJson(`/api/sessions/${session.id}/attendance`),
          apiJson(`/api/sessions/${session.id}/failed-attempts`),
        ]);
        if (!cancelled) {
          setRows(attendanceData);
          setFailedAttempts(failedData);
        }
      } catch {
        // Keep previous rows if a single poll hiccups
      }
    }

    fetchAttendanceAndAttempts();
    const pollId = setInterval(fetchAttendanceAndAttempts, 5000);
    return () => {
      cancelled = true;
      clearInterval(pollId);
    };
  }, [session?.id]);

  async function handleStartSession(e) {
    e.preventDefault();
    setError('');
    setInfo('');
    setLoading(true);
    try {
      const pos = await getCurrentPosition();
      const created = await apiJson('/api/sessions/start', {
        method: 'POST',
        body: JSON.stringify({
          subject: subject.trim(),
          teacherLat: pos.lat,
          teacherLng: pos.lng,
          radiusMeters: Number(radiusMeters) || 30,
          lateAfterMinutes: lateAfterMinutes === '' ? 10 : Number(lateAfterMinutes),
        }),
      });
      setSession(created);
      setRows([]);
      setFailedAttempts([]);
      setMonitorTab('attendance');
      setInfo(`Session #${created.id} started at (${pos.lat.toFixed(5)}, ${pos.lng.toFixed(5)})`);
    } catch (err) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  }

  async function handleEndSession() {
    if (!session) return;
    setError('');
    setLoading(true);
    try {
      const ended = await apiJson(`/api/sessions/${session.id}/end`, { method: 'POST' });
      setSession(ended);
      setQrToken('');
      setInfo(`Session #${ended.id} ended.`);
    } catch (err) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  }

  async function handleCopyToken() {
    if (!qrToken) return;
    try {
      await navigator.clipboard.writeText(qrToken);
      setCopied(true);
      setTimeout(() => setCopied(false), 1800);
    } catch {
      // Clipboard API fallback ignored
    }
  }

  async function handleManualOverride(e) {
    e.preventDefault();
    if (!session) return;
    setError('');
    setInfo('');
    setManualLoading(true);
    try {
      const updated = await apiJson(`/api/sessions/${session.id}/manual-mark`, {
        method: 'POST',
        body: JSON.stringify({
          studentEmail: manualEmail.trim(),
          status: manualStatus,
          reason: manualReason.trim(),
        }),
      });
      setRows((prev) => {
        const without = prev.filter((r) => r.studentId !== updated.studentId);
        return [...without, updated];
      });
      setManualEmail('');
      setManualReason('');
      setMonitorTab('attendance');
      setInfo(`Manually marked ${updated.studentName} as ${updated.status} (${updated.overrideReason}).`);
    } catch (err) {
      setError(err.message);
    } finally {
      setManualLoading(false);
    }
  }

  function exportCsv() {
    if (!rows.length) return;
    const header = [
      'Student ID',
      'Name',
      'Email',
      'Status',
      'Distance (m)',
      'Face Score',
      'Voice Score',
      'Manual Override',
      'Override Reason',
      'Marked At',
    ];
    const lines = rows.map((r) => [
      r.studentId,
      `"${(r.studentName || '').replace(/"/g, '""')}"`,
      r.studentEmail,
      r.status,
      r.distanceMeters ?? '',
      r.faceScore ?? '',
      r.voiceScore ?? '',
      r.manualOverride ? 'YES' : 'NO',
      `"${(r.overrideReason || '').replace(/"/g, '""')}"`,
      r.markedAt ?? '',
    ]);
    const csv = [header.join(','), ...lines.map((l) => l.join(','))].join('\n');
    const blob = new Blob([csv], { type: 'text/csv;charset=utf-8;' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `attendance-session-${session?.id || 'export'}.csv`;
    link.click();
    URL.revokeObjectURL(url);
  }

  return (
    <div className="container teacher-workspace">
      {/* Header + Live KPI Strip */}
      <div className="teacher-header">
        <div>
          <p className="student-eyebrow">FACULTY COMMAND CENTER</p>
          <h1 className="student-title">
            Welcome, <span className="hero-highlight">{firstName}.</span>
          </h1>
        </div>

        <div className="teacher-kpis">
          <div className="kpi-pill">
            <span className="kpi-val">{presentCount}</span>
            <span className="kpi-label">Present</span>
          </div>
          <div className="kpi-pill">
            <span className="kpi-val kpi-warn">{lateCount}</span>
            <span className="kpi-label">Late</span>
          </div>
          <div className="kpi-pill">
            <span className="kpi-val kpi-danger">{failedAttempts.length}</span>
            <span className="kpi-label">Flagged</span>
          </div>
        </div>
      </div>

      {error && <div className="alert alert-error">{error}</div>}
      {info && <div className="alert alert-info">{info}</div>}

      {/* Balanced 2-Column Command Grid */}
      <div className="teacher-grid">
        {/* Left: Compact Session Controls */}
        <div className="card teacher-card">
          <div className="btn-row" style={{ justifyContent: 'space-between', marginBottom: '0.25rem' }}>
            <h2 style={{ marginBottom: 0 }}>Start Class Session</h2>
            {session && (
              <span className={`badge ${session.active ? 'badge-success' : 'badge-danger'}`}>
                {session.active ? 'LIVE' : 'ENDED'}
              </span>
            )}
          </div>
          <p className="subtitle">Captures your browser GPS as the classroom geofence center.</p>

          <form onSubmit={handleStartSession} className="teacher-form">
            <div className="form-group">
              <label htmlFor="subject">Subject</label>
              <input
                id="subject"
                value={subject}
                onChange={(e) => setSubject(e.target.value)}
                required
              />
            </div>

            <div className="grid-2" style={{ gap: '0.85rem' }}>
              <div className="form-group">
                <label htmlFor="radius">Geofence Radius (m)</label>
                <input
                  id="radius"
                  type="number"
                  min="5"
                  max="500"
                  value={radiusMeters}
                  onChange={(e) => setRadiusMeters(e.target.value)}
                />
              </div>
              <div className="form-group">
                <label htmlFor="lateAfter">Late After (min)</label>
                <input
                  id="lateAfter"
                  type="number"
                  min="0"
                  max="120"
                  value={lateAfterMinutes}
                  onChange={(e) => setLateAfterMinutes(e.target.value)}
                />
              </div>
            </div>

            <div className="btn-row" style={{ marginTop: '0.35rem' }}>
              <button
                type="submit"
                className="hero-cta hero-cta-primary"
                disabled={loading || session?.active}
              >
                <span>{loading ? 'Starting...' : 'Start Session'}</span>
                <span className="hero-cta-arrow hero-cta-arrow-yellow" aria-hidden="true">→</span>
              </button>
              {session?.active && (
                <button
                  type="button"
                  className="btn btn-danger"
                  onClick={handleEndSession}
                  disabled={loading}
                >
                  End Session
                </button>
              )}
            </div>
          </form>

          {session && (
            <div className="session-meta-strip">
              <span><strong>#{session.id}</strong> · {session.subject}</span>
              <span>{session.radiusMeters}m radius · Late after {session.lateAfterMinutes ?? 10}m</span>
              <span className="mono">{session.teacherLat.toFixed(5)}, {session.teacherLng.toFixed(5)}</span>
            </div>
          )}
        </div>

        {/* Right: 3D Beacon / Live Rotating QR Stage */}
        <div className="card teacher-card teacher-qr-card">
          <div className="btn-row" style={{ justifyContent: 'space-between', marginBottom: '0.25rem' }}>
            <h2 style={{ marginBottom: 0 }}>Live Rotating QR Code</h2>
            {session?.active && <span className="badge badge-warning">{countdown}s</span>}
          </div>
          <p className="subtitle">Refreshes every 30s (backend expires tokens after 35s).</p>

          <div className="teacher-qr-stage">
            {session?.active && qrToken ? (
              <>
                <canvas ref={canvasRef} className="teacher-qr-canvas" />
                <div className="progress-track">
                  <div
                    className="progress-fill"
                    style={{ width: `${(countdown / QR_REFRESH_SECONDS) * 100}%` }}
                  />
                </div>
                <div className="teacher-token-copy">
                  <span className="mono muted">{qrToken}</span>
                  <button type="button" className="btn btn-secondary" onClick={handleCopyToken}>
                    {copied ? 'Copied' : 'Copy'}
                  </button>
                </div>
              </>
            ) : (
              <>
                <TeacherBeacon3D theme={theme} />
                <p className="muted" style={{ margin: '0.5rem 0 0', textAlign: 'center' }}>
                  Start a session to broadcast your rotating QR code.
                </p>
              </>
            )}
          </div>
        </div>
      </div>

      {/* Unified Tabbed Monitor Card (Elegant Space Management) */}
      <div className="card teacher-monitor-card">
        <div className="teacher-monitor-bar">
          <div className="monitor-tabs" role="tablist" aria-label="Session monitor views">
            <button
              type="button"
              role="tab"
              aria-selected={monitorTab === 'attendance'}
              className={`monitor-tab ${monitorTab === 'attendance' ? 'active' : ''}`}
              onClick={() => setMonitorTab('attendance')}
            >
              Live Attendance ({rows.length})
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={monitorTab === 'flagged'}
              className={`monitor-tab ${monitorTab === 'flagged' ? 'active' : ''}`}
              onClick={() => setMonitorTab('flagged')}
            >
              Flagged Attempts ({failedAttempts.length})
            </button>
            {session && (
              <button
                type="button"
                role="tab"
                aria-selected={monitorTab === 'override'}
                className={`monitor-tab ${monitorTab === 'override' ? 'active' : ''}`}
                onClick={() => setMonitorTab('override')}
              >
                Manual Override
              </button>
            )}
          </div>

          <button
            type="button"
            className="btn btn-secondary"
            onClick={exportCsv}
            disabled={!rows.length}
          >
            Export CSV
          </button>
        </div>

        {monitorTab === 'attendance' && (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Student</th>
                  <th>Email</th>
                  <th>Status</th>
                  <th>Distance (m)</th>
                  <th>Face Score</th>
                  <th>Voice Score</th>
                  <th>Marked At</th>
                </tr>
              </thead>
              <tbody>
                {rows.length === 0 ? (
                  <tr>
                    <td colSpan={7} className="muted" style={{ textAlign: 'center', padding: '2rem' }}>
                      {session ? 'Waiting for verified student check-ins...' : 'No active session selected yet.'}
                    </td>
                  </tr>
                ) : (
                  rows.map((r) => (
                    <tr key={r.attendanceId}>
                      <td><strong>{r.studentName}</strong></td>
                      <td>{r.studentEmail}</td>
                      <td>
                        <span className={`badge ${r.status === 'LATE' ? 'badge-warning' : 'badge-success'}`}>
                          {r.status}
                        </span>
                        {r.manualOverride && (
                          <div className="muted" style={{ fontSize: '0.75rem', marginTop: '0.2rem' }}>
                            Manual: {r.overrideReason}
                          </div>
                        )}
                      </td>
                      <td>{r.distanceMeters != null ? r.distanceMeters.toFixed(2) : '-'}</td>
                      <td>{r.faceScore != null ? r.faceScore.toFixed(4) : '-'}</td>
                      <td>{r.voiceScore != null ? r.voiceScore.toFixed(4) : '-'}</td>
                      <td>{r.markedAt ? new Date(r.markedAt).toLocaleTimeString() : '-'}</td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        )}

        {monitorTab === 'flagged' && (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Student</th>
                  <th>Stage</th>
                  <th>Reason</th>
                  <th>Distance (m)</th>
                  <th>Face Score</th>
                  <th>Voice Score</th>
                  <th>Time</th>
                </tr>
              </thead>
              <tbody>
                {failedAttempts.length === 0 ? (
                  <tr>
                    <td colSpan={7} className="muted" style={{ textAlign: 'center', padding: '2rem' }}>
                      {session ? 'No failed attempts recorded for this session.' : 'Start a session to monitor failed attempts.'}
                    </td>
                  </tr>
                ) : (
                  failedAttempts.map((a) => (
                    <tr key={a.attemptId}>
                      <td>
                        <strong>{a.studentName}</strong>
                        <div className="muted" style={{ fontSize: '0.78rem' }}>{a.studentEmail}</div>
                      </td>
                      <td>
                        <span className="badge badge-danger">{a.stage}</span>
                      </td>
                      <td>{a.reason}</td>
                      <td>{a.distanceMeters != null ? a.distanceMeters.toFixed(2) : '-'}</td>
                      <td>{a.faceScore != null ? a.faceScore.toFixed(4) : '-'}</td>
                      <td>{a.voiceScore != null ? a.voiceScore.toFixed(4) : '-'}</td>
                      <td>{a.attemptedAt ? new Date(a.attemptedAt).toLocaleTimeString() : '-'}</td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        )}

        {monitorTab === 'override' && session && (
          <form onSubmit={handleManualOverride} className="grid-2" style={{ alignItems: 'end', paddingTop: '0.4rem' }}>
            <div className="form-group" style={{ marginBottom: 0 }}>
              <label htmlFor="manualEmail">Student Email</label>
              <input
                id="manualEmail"
                type="email"
                placeholder="student@college.edu"
                value={manualEmail}
                onChange={(e) => setManualEmail(e.target.value)}
                required
              />
            </div>
            <div className="form-group" style={{ marginBottom: 0 }}>
              <label htmlFor="manualStatus">Status</label>
              <select
                id="manualStatus"
                value={manualStatus}
                onChange={(e) => setManualStatus(e.target.value)}
              >
                <option value="PRESENT">PRESENT</option>
                <option value="LATE">LATE</option>
              </select>
            </div>
            <div className="form-group" style={{ marginBottom: 0 }}>
              <label htmlFor="manualReason">Reason</label>
              <input
                id="manualReason"
                placeholder="e.g. Phone dead, GPS drift"
                value={manualReason}
                onChange={(e) => setManualReason(e.target.value)}
                required
              />
            </div>
            <div>
              <button
                type="submit"
                className="btn btn-primary"
                style={{ width: '100%' }}
                disabled={manualLoading}
              >
                {manualLoading ? 'Saving...' : 'Mark Manually'}
              </button>
            </div>
          </form>
        )}
      </div>
    </div>
  );
}
