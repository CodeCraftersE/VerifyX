import { useEffect, useRef, useState } from 'react';

/**
 * Reusable webcam selfie capture (getUserMedia + canvas) and 4-second voice recorder (MediaRecorder).
 */
export function SelfieCapture({ onCapture, previewUrl, disabled }) {
  const videoRef = useRef(null);
  const streamRef = useRef(null);
  const [cameraOn, setCameraOn] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    return () => stopCamera();
  }, []);

  useEffect(() => {
    if (cameraOn && videoRef.current && streamRef.current) {
      const video = videoRef.current;
      video.srcObject = streamRef.current;
      video.play().catch(() => {});
    }
  }, [cameraOn]);

  async function startCamera() {
    setError('');
    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        video: { facingMode: 'user', width: { ideal: 640 }, height: { ideal: 480 } },
        audio: false,
      });
      streamRef.current = stream;
      setCameraOn(true);
    } catch (err) {
      setError(err.message || 'Camera access denied.');
    }
  }

  function stopCamera() {
    if (streamRef.current) {
      streamRef.current.getTracks().forEach((track) => track.stop());
      streamRef.current = null;
    }
    setCameraOn(false);
  }

  function takeSnapshot() {
    const video = videoRef.current;
    if (!video || video.videoWidth === 0 || video.videoHeight === 0) {
      setError('Camera is still initializing. Please wait a second and try again.');
      return;
    }
    const canvas = document.createElement('canvas');
    canvas.width = video.videoWidth;
    canvas.height = video.videoHeight;
    const ctx = canvas.getContext('2d');
    ctx.drawImage(video, 0, 0, canvas.width, canvas.height);

    canvas.toBlob(
      (blob) => {
        if (!blob) return;
        const file = new File([blob], 'selfie.jpg', { type: 'image/jpeg' });
        const url = URL.createObjectURL(blob);
        onCapture(file, url);
        stopCamera();
      },
      'image/jpeg',
      0.92
    );
  }

  return (
    <div>
      {error && <div className="alert alert-error">{error}</div>}
      <div className="media-box">
        {cameraOn ? (
          <video ref={videoRef} autoPlay playsInline muted />
        ) : previewUrl ? (
          <img src={previewUrl} alt="Captured selfie" />
        ) : (
          <div className="media-placeholder">Camera preview will appear here</div>
        )}
      </div>
      <div className="btn-row">
        {!cameraOn ? (
          <button type="button" className="btn btn-secondary" onClick={startCamera} disabled={disabled}>
            {previewUrl ? 'Retake Selfie' : 'Open Camera'}
          </button>
        ) : (
          <>
            <button type="button" className="btn btn-primary" onClick={takeSnapshot} disabled={disabled}>
              Capture Snapshot
            </button>
            <button type="button" className="btn btn-secondary" onClick={stopCamera}>
              Cancel
            </button>
          </>
        )}
      </div>
    </div>
  );
}

/**
 * Continuous auto-timed 2-frame head-turn liveness capture:
 * Opens the webcam once, captures Frame 1 (straight), immediately prompts the
 * server-issued direction (LEFT or RIGHT), and auto-captures Frame 2 1.5s later
 * from the same uninterrupted stream (eliminating time to swipe gallery photos).
 */
export function LivenessCapture({ direction = 'LEFT', onCaptureBoth, previewUrl1, previewUrl2, disabled }) {
  const videoRef = useRef(null);
  const streamRef = useRef(null);
  const timersRef = useRef([]);
  const [cameraOn, setCameraOn] = useState(false);
  const [phase, setPhase] = useState('idle'); // idle | ready | straight | turn | done
  const [prompt, setPrompt] = useState('');
  const [error, setError] = useState('');

  useEffect(() => {
    return () => stopCamera();
  }, []);

  useEffect(() => {
    if (cameraOn && videoRef.current && streamRef.current) {
      const video = videoRef.current;
      video.srcObject = streamRef.current;
      video.play().catch(() => {});
    }
  }, [cameraOn]);

  function clearTimers() {
    timersRef.current.forEach((id) => clearTimeout(id));
    timersRef.current = [];
  }

  function stopCamera() {
    clearTimers();
    if (streamRef.current) {
      streamRef.current.getTracks().forEach((track) => track.stop());
      streamRef.current = null;
    }
    setCameraOn(false);
    setPhase('idle');
    setPrompt('');
  }

  function grabFrameBlob(name) {
    return new Promise((resolve, reject) => {
      const video = videoRef.current;
      if (!video || video.videoWidth === 0 || video.videoHeight === 0) {
        reject(new Error('Camera stream is not ready yet.'));
        return;
      }
      const canvas = document.createElement('canvas');
      canvas.width = video.videoWidth;
      canvas.height = video.videoHeight;
      const ctx = canvas.getContext('2d');
      ctx.drawImage(video, 0, 0, canvas.width, canvas.height);
      canvas.toBlob(
        (blob) => {
          if (!blob) {
            reject(new Error('Failed to capture camera frame.'));
            return;
          }
          const file = new File([blob], name, { type: 'image/jpeg' });
          resolve({ file, url: URL.createObjectURL(blob) });
        },
        'image/jpeg',
        0.92
      );
    });
  }

  async function openLiveCamera() {
    setError('');
    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        video: { facingMode: 'user', width: { ideal: 640 }, height: { ideal: 480 } },
        audio: false,
      });
      streamRef.current = stream;
      setCameraOn(true);
      setPhase('ready');
      setPrompt('Center your face, then click Start Live Check.');
    } catch (err) {
      setError(err.message || 'Camera access denied.');
    }
  }

  function startSequence() {
    setError('');
    clearTimers();
    setPhase('straight');
    setPrompt('Hold still — looking STRAIGHT at the camera...');

    const t1 = setTimeout(async () => {
      try {
        const f1 = await grabFrameBlob('face_straight.jpg');
        setPhase('turn');
        const arrow = direction === 'LEFT' ? '← TURN LEFT' : 'TURN RIGHT →';
        setPrompt(`${arrow} slightly right now! Auto-capturing in 1.5s...`);

        const t2 = setTimeout(async () => {
          try {
            const f2 = await grabFrameBlob('face_turned.jpg');
            onCaptureBoth(f1, f2);
            stopCamera();
            setPhase('done');
          } catch (err) {
            setError(err.message);
            stopCamera();
          }
        }, 1500);
        timersRef.current.push(t2);
      } catch (err) {
        setError(err.message);
        stopCamera();
      }
    }, 900);
    timersRef.current.push(t1);
  }

  return (
    <div>
      {error && <div className="alert alert-error">{error}</div>}
      <div className="alert alert-info" style={{ textAlign: 'center', marginBottom: '0.7rem' }}>
        <div style={{ fontSize: '0.78rem', textTransform: 'uppercase', letterSpacing: '0.04em' }}>
          Random Liveness Challenge
        </div>
        <div style={{ fontSize: '1.15rem', fontWeight: 700, marginTop: '0.15rem', color: 'var(--primary)' }}>
          Look STRAIGHT, then {direction === 'LEFT' ? '← TURN LEFT' : 'TURN RIGHT →'}
        </div>
      </div>

      {prompt && cameraOn && (
        <div className="alert alert-warning" style={{ textAlign: 'center', fontWeight: 600 }}>
          {prompt}
        </div>
      )}

      {cameraOn ? (
        <div className="media-box">
          <video ref={videoRef} autoPlay playsInline muted />
        </div>
      ) : previewUrl1 && previewUrl2 ? (
        <div className="grid-2" style={{ marginBottom: '0.65rem' }}>
          <div>
            <div className="muted" style={{ marginBottom: '0.25rem' }}>Frame 1 (Straight)</div>
            <div className="media-box" style={{ minHeight: '150px' }}>
              <img src={previewUrl1} alt="Frame 1 straight" />
            </div>
          </div>
          <div>
            <div className="muted" style={{ marginBottom: '0.25rem' }}>Frame 2 (Turned {direction})</div>
            <div className="media-box" style={{ minHeight: '150px' }}>
              <img src={previewUrl2} alt="Frame 2 turned" />
            </div>
          </div>
        </div>
      ) : (
        <div className="media-box">
          <div className="media-placeholder">Live camera will auto-capture 2 continuous frames</div>
        </div>
      )}

      <div className="btn-row">
        {!cameraOn ? (
          <button type="button" className="btn btn-secondary" onClick={openLiveCamera} disabled={disabled}>
            {previewUrl1 && previewUrl2 ? 'Redo Live Check' : 'Open Camera for Live Check'}
          </button>
        ) : (
          <>
            <button
              type="button"
              className="btn btn-primary"
              onClick={startSequence}
              disabled={disabled || phase === 'straight' || phase === 'turn'}
            >
              {phase === 'ready' ? 'Start Live Check (Auto 2.4s)' : 'Capturing...'}
            </button>
            <button type="button" className="btn btn-secondary" onClick={stopCamera}>
              Cancel
            </button>
          </>
        )}
      </div>
    </div>
  );
}

export function VoiceRecorder({ onRecord, audioUrl, durationSeconds = 4, disabled, promptCode }) {
  const [recording, setRecording] = useState(false);
  const [secondsLeft, setSecondsLeft] = useState(durationSeconds);
  const [error, setError] = useState('');
  const timerRef = useRef(null);
  const recorderRef = useRef(null);

  useEffect(() => {
    return () => {
      if (timerRef.current) clearInterval(timerRef.current);
      if (recorderRef.current && recorderRef.current.state !== 'inactive') {
        recorderRef.current.stop();
      }
    };
  }, []);

  async function startRecording() {
    setError('');
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: true, video: false });
      const mimeType = MediaRecorder.isTypeSupported('audio/webm;codecs=opus')
        ? 'audio/webm;codecs=opus'
        : MediaRecorder.isTypeSupported('audio/webm')
          ? 'audio/webm'
          : '';

      const recorder = mimeType ? new MediaRecorder(stream, { mimeType }) : new MediaRecorder(stream);
      const chunks = [];
      recorderRef.current = recorder;

      recorder.ondataavailable = (e) => {
        if (e.data && e.data.size > 0) chunks.push(e.data);
      };

      recorder.onstop = () => {
        stream.getTracks().forEach((t) => t.stop());
        if (timerRef.current) clearInterval(timerRef.current);
        const type = recorder.mimeType || 'audio/webm';
        const ext = type.includes('webm') ? 'webm' : 'wav';
        const blob = new Blob(chunks, { type });
        const file = new File([blob], `voice.${ext}`, { type });
        const url = URL.createObjectURL(blob);
        onRecord(file, url);
        setRecording(false);
        setSecondsLeft(durationSeconds);
      };

      setRecording(true);
      setSecondsLeft(durationSeconds);
      recorder.start();

      let remaining = durationSeconds;
      timerRef.current = setInterval(() => {
        remaining -= 1;
        setSecondsLeft(remaining);
        if (remaining <= 0 && recorder.state !== 'inactive') {
          clearInterval(timerRef.current);
          recorder.stop();
        }
      }, 1000);
    } catch (err) {
      setError(err.message || 'Microphone access denied.');
    }
  }

  return (
    <div>
      {error && <div className="alert alert-error">{error}</div>}
      {promptCode ? (
        <div
          className="alert alert-info"
          style={{ textAlign: 'center', marginBottom: '0.7rem' }}
        >
          <div style={{ fontSize: '0.78rem', textTransform: 'uppercase', letterSpacing: '0.04em' }}>
            Live Voice Challenge — Say clearly:
          </div>
          <div
            className="mono"
            style={{ fontSize: '1.35rem', fontWeight: 700, marginTop: '0.2rem', color: 'var(--primary)' }}
          >
            {promptCode}
          </div>
        </div>
      ) : (
        <p className="muted" style={{ marginTop: 0 }}>
          Read clearly: <em>&quot;Hello, I am physically present in class today.&quot;</em>
        </p>
      )}
      <div className="btn-row" style={{ marginBottom: '0.65rem' }}>
        <button
          type="button"
          className={recording ? 'btn btn-danger' : 'btn btn-secondary'}
          onClick={startRecording}
          disabled={recording || disabled}
        >
          {recording
            ? `Recording... ${secondsLeft}s left`
            : audioUrl
              ? `Re-record ${durationSeconds}s Voice`
              : `Record ${durationSeconds}s Voice`}
        </button>
      </div>
      {audioUrl && (
        <audio controls src={audioUrl} style={{ width: '100%' }}>
          Your browser does not support audio playback.
        </audio>
      )}
    </div>
  );
}
