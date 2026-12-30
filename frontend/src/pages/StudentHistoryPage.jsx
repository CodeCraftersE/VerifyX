import { useEffect, useState } from 'react';
import { apiJson } from '../api';

export default function StudentHistoryPage() {
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  async function loadHistory() {
    setError('');
    setLoading(true);
    try {
      const resp = await apiJson('/api/attendance/my-history');
      setData(resp);
    } catch (err) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    loadHistory();
  }, []);

  if (loading) {
    return (
      <div className="container">
        <div className="card">
          <p className="muted" style={{ margin: 0 }}>Loading attendance history...</p>
        </div>
      </div>
    );
  }

  const overall = data?.overall;
  const bySubject = data?.bySubject || [];
  const recentRecords = data?.recentRecords || [];

  return (
    <div className="container">
      {error && <div className="alert alert-error">{error}</div>}

      {overall && (
        <div className="card">
          <div className="btn-row" style={{ justifyContent: 'space-between' }}>
            <div>
              <h2 style={{ marginBottom: '0.2rem' }}>My Attendance Summary</h2>
              <p className="subtitle" style={{ marginBottom: 0 }}>
                Minimum university requirement: <strong>75%</strong>
              </p>
            </div>
            <button type="button" className="btn btn-secondary" onClick={loadHistory}>
              Refresh
            </button>
          </div>

          <div className="score-grid" style={{ marginTop: '1rem' }}>
            <div className="score-box">
              <div className="label">Overall Percentage</div>
              <div className="val" style={{ color: overall.belowThreshold ? 'var(--danger)' : 'var(--success)' }}>
                {overall.percentage.toFixed(1)}%
              </div>
            </div>
            <div className="score-box">
              <div className="label">Attended / Total (Late)</div>
              <div className="val">
                {overall.attendedClasses} / {overall.totalClasses} ({overall.lateClasses} late)
              </div>
            </div>
            <div className="score-box">
              <div className="label">Classes Missed</div>
              <div className="val">{overall.missedClasses}</div>
            </div>
          </div>

          {overall.belowThreshold ? (
            <div className="alert alert-error" style={{ marginTop: '0.9rem', marginBottom: 0 }}>
              <strong>Shortage Warning (&lt; 75%):</strong> Need{' '}
              <strong>{overall.classesNeededFor75}</strong> more consecutive{' '}
              {overall.classesNeededFor75 === 1 ? 'class' : 'classes'} to reach 75%.
            </div>
          ) : (
            <div className="alert alert-success" style={{ marginTop: '0.9rem', marginBottom: 0 }}>
              You are above the 75% attendance requirement.
            </div>
          )}
        </div>
      )}

      <div className="card">
        <h2>By Subject</h2>
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Subject</th>
                <th>Attended</th>
                <th>Late</th>
                <th>Missed</th>
                <th>Total</th>
                <th>Percentage</th>
                <th>Status</th>
              </tr>
            </thead>
            <tbody>
              {bySubject.length === 0 ? (
                <tr>
                  <td colSpan={7} className="muted" style={{ textAlign: 'center', padding: '1.25rem' }}>
                    No class sessions recorded yet.
                  </td>
                </tr>
              ) : (
                bySubject.map((s) => (
                  <tr key={s.subject}>
                    <td><strong>{s.subject}</strong></td>
                    <td>{s.attendedClasses}</td>
                    <td>{s.lateClasses}</td>
                    <td>{s.missedClasses}</td>
                    <td>{s.totalClasses}</td>
                    <td><strong>{s.percentage.toFixed(1)}%</strong></td>
                    <td>
                      {s.belowThreshold ? (
                        <span className="badge badge-danger">
                          Need {s.classesNeededFor75} more {s.classesNeededFor75 === 1 ? 'class' : 'classes'} for 75%
                        </span>
                      ) : (
                        <span className="badge badge-success">On Track</span>
                      )}
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </div>

      <div className="card">
        <h2>Recent Class Records</h2>
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Session</th>
                <th>Subject</th>
                <th>Date</th>
                <th>Status</th>
                <th>Distance (m)</th>
                <th>Face Score</th>
                <th>Voice Score</th>
              </tr>
            </thead>
            <tbody>
              {recentRecords.length === 0 ? (
                <tr>
                  <td colSpan={7} className="muted" style={{ textAlign: 'center', padding: '1.25rem' }}>
                    No sessions found yet.
                  </td>
                </tr>
              ) : (
                recentRecords.map((r) => (
                  <tr key={r.sessionId}>
                    <td>#{r.sessionId}</td>
                    <td>{r.subject}</td>
                    <td>{r.sessionDate ? new Date(r.sessionDate).toLocaleString() : '-'}</td>
                    <td>
                      <span
                        className={`badge ${
                          r.status === 'PRESENT'
                            ? 'badge-success'
                            : r.status === 'LATE'
                              ? 'badge-warning'
                              : 'badge-danger'
                        }`}
                      >
                        {r.status}
                      </span>
                      {r.manualOverride && (
                        <div className="muted" style={{ fontSize: '0.75rem', marginTop: '0.15rem' }}>
                          Manual: {r.overrideReason}
                        </div>
                      )}
                    </td>
                    <td>{r.distanceMeters != null ? r.distanceMeters.toFixed(2) : '-'}</td>
                    <td>{r.faceScore != null ? r.faceScore.toFixed(4) : '-'}</td>
                    <td>{r.voiceScore != null ? r.voiceScore.toFixed(4) : '-'}</td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
}
