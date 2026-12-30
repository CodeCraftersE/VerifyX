import { useEffect, useRef, useState } from 'react';
import { Html5Qrcode } from 'html5-qrcode';
import { apiJson, apiMultipart, getCurrentPosition } from '../api';
import { getAuth } from '../auth';
import studentScanImg from '../assets/student-scan.png';
import { LivenessCapture, VoiceRecorder } from '../components/BiometricCapture';

const SCANNER_ELEMENT_ID = 'qr-reader-box';

export default function StudentAttendancePage() {
  const auth = getAuth();
  const firstName = auth?.name ? auth.name.split(' ')[0] : 'Student';

  const [scanning, setScanning] = useState(false);
  const [qrToken, setQrToken] = useState('');
  const [validating, setValidating] = useState(false);
  const [qrError, setQrError] = useState('');

  // Step 2 state (after QR + GPS accepted)
  const [verifySession, setVerifySession] = useState(null);
  const [verifySecondsLeft, setVerifySecondsLeft] = useState(120);
  const [faceFile, setFaceFile] = useState(null);
  const [faceUrl, setFaceUrl] = useState('');
  const [faceFile2, setFaceFile2] = useState(null);
  const [faceUrl2, setFaceUrl2] = useState('');
  const [voiceFile, setVoiceFile] = useState(null);
  const [voiceUrl, setVoiceUrl] = useState('');
  const [submitting, setSubmitting] = useState(false);

  // Final pass/fail result
  const [result, setResult] = useState(null);
  const [markError, setMarkError] = useState('');

  const scannerRef = useRef(null);

  const currentStep = result ? 3 : verifySession ? 2 : 1;

  useEffect(() => {
    return () => {
      stopScanner();
    };
  }, []);

  // Countdown for 2-minute verificationToken
  useEffect(() => {
    if (!verifySession) return;
    const id = setInterval(() => {
      setVerifySecondsLeft((prev) => (prev > 0 ? prev - 1 : 0));
    }, 1000);
    return () => clearInterval(id);
  }, [verifySession]);

  async function startScanner() {
    setQrError('');
    try {
      const scanner = new Html5Qrcode(SCANNER_ELEMENT_ID);
      scannerRef.current = scanner;
      setScanning(true);

      await scanner.start(
        { facingMode: 'environment' },
        { fps: 10, qrbox: { width: 220, height: 220 } },
        async (decodedText) => {
          setQrToken(decodedText);
          await stopScanner();
          await validateQrAndGps(decodedText);
        },
        () => {}
      );
    } catch (err) {
      setScanning(false);
      setQrError(err.message || 'Could not start QR camera scanner.');
    }
  }

  async function stopScanner() {
    if (scannerRef.current) {
      try {
        await scannerRef.current.stop();
        scannerRef.current.clear();
      } catch {
        // Ignore stop errors if scanner wasn't active
      }
      scannerRef.current = null;
    }
    setScanning(false);
  }

  function clearCapturedBiometrics() {
    if (faceUrl) URL.revokeObjectURL(faceUrl);
    if (faceUrl2) URL.revokeObjectURL(faceUrl2);
    if (voiceUrl) URL.revokeObjectURL(voiceUrl);
    setFaceFile(null);
    setFaceUrl('');
    setFaceFile2(null);
    setFaceUrl2('');
    setVoiceFile(null);
    setVoiceUrl('');
  }

  async function validateQrAndGps(tokenToValidate) {
    const token = (tokenToValidate || qrToken).trim();
    if (!token) {
      setQrError('Scan a QR code or paste a live QR token first.');
      return;
    }

    setQrError('');
    setResult(null);
    setMarkError('');
    clearCapturedBiometrics();
    setValidating(true);

    try {
      const pos = await getCurrentPosition();
      const data = await apiJson('/api/attendance/validate-qr', {
        method: 'POST',
        body: JSON.stringify({
          qrToken: token,
          studentLat: pos.lat,
          studentLng: pos.lng,
        }),
      });
      setVerifySession(data);
      setVerifySecondsLeft(data.expiresInSeconds || 120);
    } catch (err) {
      setVerifySession(null);
      setQrError(err.message);
    } finally {
      setValidating(false);
    }
  }

  async function submitAttendance() {
    if (!verifySession || !faceFile || !faceFile2 || !voiceFile) return;
    setMarkError('');
    setResult(null);
    setSubmitting(true);

    try {
      const form = new FormData();
      form.append('verificationToken', verifySession.verificationToken);
      form.append('faceImage', faceFile);
      form.append('faceImage2', faceFile2);
      form.append('voiceAudio', voiceFile);

      const data = await apiMultipart('/api/attendance/mark', form);
      setResult(data);
    } catch (err) {
      setMarkError(err.message);
    } finally {
      setSubmitting(false);
    }
  }

  function resetFlow() {
    setVerifySession(null);
    setQrToken('');
    clearCapturedBiometrics();
    setResult(null);
    setQrError('');
    setMarkError('');
  }

  return (
    <div className="container student-workspace">
      {/* Header Greeting & 3-Step Verification Rail */}
      <div className="student-header">
        <div>
          <p className="student-eyebrow">STUDENT CHECK-IN</p>
          <h1 className="student-title">
            Ready to check in, <span className="hero-highlight">{firstName}?</span>
          </h1>
        </div>

        <div className="stepper" aria-label="Check-in progress">
          {[
            { num: '01', label: 'QR & GPS' },
            { num: '02', label: 'Face & Voice' },
            { num: '03', label: 'Verified' },
          ].map((step, idx) => {
            const stepNum = idx + 1;
            const state =
              currentStep > stepNum
                ? 'done'
                : currentStep === stepNum
                  ? 'active'
                  : 'upcoming';
            return (
              <div key={step.num} className={`step-pill step-${state}`}>
                <span className="step-num">{state === 'done' ? '✓' : step.num}</span>
                <span className="step-label">{step.label}</span>
              </div>
            );
          })}
        </div>
      </div>

      {/* Asymmetric Split Layout: Interactive Card + 3D Security Visual */}
      <div className="student-split">
        <div className="card student-main-card">
          <div className="btn-row" style={{ justifyContent: 'space-between', marginBottom: '0.35rem' }}>
            <h2 style={{ marginBottom: 0 }}>Scan Live QR &amp; Verify Location</h2>
            <span className="badge badge-info">Step 01</span>
          </div>
          <p className="subtitle">
            Scan your teacher&apos;s rotating QR code. Your GPS is checked against the classroom geofence automatically.
          </p>

          {qrError && <div className="alert alert-error">{qrError}</div>}

          <div
            id={SCANNER_ELEMENT_ID}
            className={`scanner-stage ${scanning ? 'scanner-active' : ''}`}
          />

          <div className="btn-row" style={{ marginBottom: '1.1rem' }}>
            {!scanning ? (
              <button
                type="button"
                className="hero-cta hero-cta-primary"
                onClick={startScanner}
                disabled={validating}
              >
                <span>Scan QR with Camera</span>
                <span className="hero-cta-arrow hero-cta-arrow-yellow" aria-hidden="true">→</span>
              </button>
            ) : (
              <button type="button" className="btn btn-danger" onClick={stopScanner}>
                Stop Scanner
              </button>
            )}
          </div>

          <div className="form-group" style={{ marginBottom: 0 }}>
            <label htmlFor="manualToken">Or paste live QR token (desktop testing)</label>
            <div className="token-row">
              <input
                id="manualToken"
                value={qrToken}
                onChange={(e) => setQrToken(e.target.value)}
                placeholder="sessionId.timestamp.hmacSignature"
              />
              <button
                type="button"
                className="btn btn-secondary"
                onClick={() => validateQrAndGps(qrToken)}
                disabled={validating || !qrToken.trim()}
              >
                {validating ? 'Checking...' : 'Validate'}
              </button>
            </div>
          </div>
        </div>

        {/* 3D Security Visual Panel */}
        <aside className="student-visual-panel" aria-label="Active verification layers">
          <div className="student-orbit student-orbit-1" aria-hidden="true">
            <span className="orbit-bit orbit-bit-a" />
            <span className="orbit-bit orbit-bit-b" />
          </div>
          <div className="student-orbit student-orbit-2" aria-hidden="true">
            <span className="orbit-bit orbit-bit-c" />
          </div>
          <div className="student-ripple student-ripple-1" aria-hidden="true" />
          <div className="student-ripple student-ripple-2" aria-hidden="true" />
          <div className="student-ripple student-ripple-3" aria-hidden="true" />

          <img
            src={studentScanImg}
            alt="3D smartphone scanning QR code with GPS pin and verification shield"
            className="student-3d-img"
          />
        </aside>
      </div>

      {/* Step 2: Biometric Liveness & Voice Verification */}
      {verifySession && !result && (
        <div className="card" style={{ marginTop: '1.25rem' }}>
          <div className="alert alert-success">
            QR &amp; GPS accepted for Session #{verifySession.sessionId} ({verifySession.distanceMeters.toFixed(1)} m away).
            Complete face &amp; voice check within <strong>{verifySecondsLeft}s</strong>.
          </div>

          {markError && (
            <div className="alert alert-error">
              <strong>FAIL — Attendance Not Marked:</strong> {markError}
            </div>
          )}

          <div>
            <h3>Live Face Liveness &amp; Anti-Spoof Check</h3>
            <p className="muted" style={{ marginTop: 0 }}>
              Captures 2 continuous frames automatically from the same live camera stream.
            </p>
            <LivenessCapture
              direction={verifySession.livenessDirection || 'LEFT'}
              previewUrl1={faceUrl}
              previewUrl2={faceUrl2}
              disabled={submitting || verifySecondsLeft === 0}
              onCaptureBoth={(f1, f2) => {
                if (faceUrl) URL.revokeObjectURL(faceUrl);
                if (faceUrl2) URL.revokeObjectURL(faceUrl2);
                setFaceFile(f1.file);
                setFaceUrl(f1.url);
                setFaceFile2(f2.file);
                setFaceUrl2(f2.url);
              }}
            />
          </div>

          <div style={{ marginTop: '1.2rem' }}>
            <h3>Live Voice (4s)</h3>
            <VoiceRecorder
              audioUrl={voiceUrl}
              durationSeconds={4}
              promptCode={verifySession.passphrase}
              disabled={submitting || verifySecondsLeft === 0}
              onRecord={(file, url) => {
                setVoiceFile(file);
                setVoiceUrl(url);
              }}
            />
          </div>

          <div className="btn-row" style={{ marginTop: '1.2rem' }}>
            <button
              type="button"
              className="btn btn-primary"
              onClick={submitAttendance}
              disabled={!faceFile || !faceFile2 || !voiceFile || submitting || verifySecondsLeft === 0}
            >
              {submitting ? 'Verifying Liveness & Biometrics...' : 'Submit Attendance'}
            </button>
            <button type="button" className="btn btn-secondary" onClick={resetFlow}>
              Start Over
            </button>
          </div>
        </div>
      )}

      {/* Step 3: Pass Result Card */}
      {result && (
        <div className="card" style={{ marginTop: '1.25rem' }}>
          <div className="alert alert-success" style={{ marginBottom: 0 }}>
            <h2 style={{ color: 'var(--success)', marginBottom: '0.35rem' }}>
              PASS — Attendance Marked {result.status}
            </h2>
            <p style={{ margin: 0 }}>
              Session #{result.sessionId} · Marked at {new Date(result.markedAt).toLocaleTimeString()}
            </p>
            <div className="score-grid">
              <div className="score-box">
                <div className="label">Distance</div>
                <div className="val">{result.distanceMeters?.toFixed(2)} m</div>
              </div>
              <div className="score-box">
                <div className="label">Face Score</div>
                <div className="val">{result.faceScore?.toFixed(4)}</div>
              </div>
              <div className="score-box">
                <div className="label">Voice Score</div>
                <div className="val">{result.voiceScore?.toFixed(4)}</div>
              </div>
            </div>
            <button type="button" className="btn btn-secondary" style={{ marginTop: '0.9rem' }} onClick={resetFlow}>
              Done / Scan Another
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
