import { useEffect, useState } from 'react';
import { apiJson, apiMultipart } from '../api';
import { SelfieCapture, VoiceRecorder } from '../components/BiometricCapture';

export default function StudentEnrollPage() {
  const [statusData, setStatusData] = useState({
    faceEnrolled: false,
    voiceEnrolled: false,
    requests: [],
  });

  const [faceFile, setFaceFile] = useState(null);
  const [faceUrl, setFaceUrl] = useState('');
  const [faceReason, setFaceReason] = useState('');
  const [faceResult, setFaceResult] = useState(null);
  const [faceError, setFaceError] = useState('');
  const [faceLoading, setFaceLoading] = useState(false);

  const [voiceFile, setVoiceFile] = useState(null);
  const [voiceUrl, setVoiceUrl] = useState('');
  const [voiceReason, setVoiceReason] = useState('');
  const [voiceResult, setVoiceResult] = useState(null);
  const [voiceError, setVoiceError] = useState('');
  const [voiceLoading, setVoiceLoading] = useState(false);

  async function loadStatus() {
    try {
      const data = await apiJson('/api/enroll/status');
      setStatusData(data);
    } catch {
      // Ignore initial status error gracefully
    }
  }

  useEffect(() => {
    loadStatus();
  }, []);

  async function submitFace() {
    if (!faceFile) return;
    setFaceError('');
    setFaceResult(null);
    setFaceLoading(true);
    try {
      const form = new FormData();
      form.append('file', faceFile);
      if (faceReason.trim()) form.append('reason', faceReason.trim());
      const data = await apiMultipart('/api/enroll/face', form);
      setFaceResult(data);
      setFaceReason('');
      await loadStatus();
    } catch (err) {
      setFaceError(err.message);
    } finally {
      setFaceLoading(false);
    }
  }

  async function submitVoice() {
    if (!voiceFile) return;
    setVoiceError('');
    setVoiceResult(null);
    setVoiceLoading(true);
    try {
      const form = new FormData();
      form.append('file', voiceFile);
      if (voiceReason.trim()) form.append('reason', voiceReason.trim());
      const data = await apiMultipart('/api/enroll/voice', form);
      setVoiceResult(data);
      setVoiceReason('');
      await loadStatus();
    } catch (err) {
      setVoiceError(err.message);
    } finally {
      setVoiceLoading(false);
    }
  }

  return (
    <div className="container">
      <div className="card">
        <h2>Biometric Enrollment &amp; Update Requests</h2>
        <p className="subtitle" style={{ marginBottom: 0 }}>
          First-time enrollment is active immediately. Any future face or voice change (e.g., wearing spectacles) is sent to the <strong>Admin for approval</strong> — your previous data stays active until approved.
        </p>
      </div>

      <div className="grid-2">
        <div className="card">
          <div className="btn-row" style={{ justifyContent: 'space-between', marginBottom: '0.5rem' }}>
            <h3 style={{ margin: 0 }}>1. Face Embedding</h3>
            <span className={`badge ${statusData.faceEnrolled ? 'badge-success' : 'badge-info'}`}>
              {statusData.faceEnrolled ? 'ENROLLED' : 'NOT ENROLLED'}
            </span>
          </div>

          {faceError && <div className="alert alert-error">{faceError}</div>}
          {faceResult && (
            <div className={`alert ${faceResult.pendingApproval ? 'alert-warning' : 'alert-success'}`}>
              {faceResult.message || `Face enrolled (${faceResult.embeddingDimensions} dimensions).`}
            </div>
          )}

          <SelfieCapture
            previewUrl={faceUrl}
            disabled={faceLoading}
            onCapture={(file, url) => {
              setFaceFile(file);
              setFaceUrl(url);
            }}
          />

          {statusData.faceEnrolled && (
            <div className="form-group" style={{ marginTop: '0.75rem', marginBottom: 0 }}>
              <label htmlFor="faceReason">Reason for update</label>
              <input
                id="faceReason"
                value={faceReason}
                onChange={(e) => setFaceReason(e.target.value)}
                placeholder="e.g. Started wearing spectacles"
              />
            </div>
          )}

          <button
            type="button"
            className="btn btn-primary"
            style={{ marginTop: '0.85rem', width: '100%' }}
            onClick={submitFace}
            disabled={!faceFile || faceLoading}
          >
            {faceLoading
              ? 'Submitting...'
              : statusData.faceEnrolled
                ? 'Request Face Update (Admin Approval)'
                : 'Enroll Face'}
          </button>
        </div>

        <div className="card">
          <div className="btn-row" style={{ justifyContent: 'space-between', marginBottom: '0.5rem' }}>
            <h3 style={{ margin: 0 }}>2. Voiceprint (4 seconds)</h3>
            <span className={`badge ${statusData.voiceEnrolled ? 'badge-success' : 'badge-info'}`}>
              {statusData.voiceEnrolled ? 'ENROLLED' : 'NOT ENROLLED'}
            </span>
          </div>

          {voiceError && <div className="alert alert-error">{voiceError}</div>}
          {voiceResult && (
            <div className={`alert ${voiceResult.pendingApproval ? 'alert-warning' : 'alert-success'}`}>
              {voiceResult.message || `Voice enrolled (${voiceResult.embeddingDimensions} dimensions).`}
            </div>
          )}

          <VoiceRecorder
            audioUrl={voiceUrl}
            durationSeconds={4}
            disabled={voiceLoading}
            onRecord={(file, url) => {
              setVoiceFile(file);
              setVoiceUrl(url);
            }}
          />

          {statusData.voiceEnrolled && (
            <div className="form-group" style={{ marginTop: '0.75rem', marginBottom: 0 }}>
              <label htmlFor="voiceReason">Reason for update</label>
              <input
                id="voiceReason"
                value={voiceReason}
                onChange={(e) => setVoiceReason(e.target.value)}
                placeholder="e.g. Recovering from cold / new mic"
              />
            </div>
          )}

          <button
            type="button"
            className="btn btn-primary"
            style={{ marginTop: '0.85rem', width: '100%' }}
            onClick={submitVoice}
            disabled={!voiceFile || voiceLoading}
          >
            {voiceLoading
              ? 'Submitting...'
              : statusData.voiceEnrolled
                ? 'Request Voice Update (Admin Approval)'
                : 'Enroll Voice'}
          </button>
        </div>
      </div>

      {statusData.requests?.length > 0 && (
        <div className="card">
          <h2>My Biometric Update Requests</h2>
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>ID</th>
                  <th>Modality</th>
                  <th>Reason</th>
                  <th>Similarity vs Old</th>
                  <th>Status</th>
                  <th>Admin Note</th>
                  <th>Requested</th>
                </tr>
              </thead>
              <tbody>
                {statusData.requests.map((r) => (
                  <tr key={r.id}>
                    <td>#{r.id}</td>
                    <td><span className="badge badge-info">{r.modality}</span></td>
                    <td>{r.reason}</td>
                    <td>{r.similarityToExisting != null ? r.similarityToExisting.toFixed(4) : '-'}</td>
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
                    <td>{r.requestedAt ? new Date(r.requestedAt).toLocaleString() : '-'}</td>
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
