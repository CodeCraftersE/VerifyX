# VerifyX — Anti-Proxy AI Attendance System

**VerifyX** is an end-to-end, multi-factor AI attendance platform that eliminates proxy attendance using **rotating HMAC-signed QR codes**, **Haversine GPS geofencing**, **2-frame directional head-turn face liveness & passive anti-spoofing**, **4-digit passphrase speaker verification**, and **per-student device binding**.

Built as a decoupled **3-service monorepo**:
- **`frontend/`** — React 18 + Vite 6 (role-based Student, Teacher & Admin portals, Dark/Light theme, mobile-friendly scanner)
- **`backend/`** — Java 17 + Spring Boot 3.4.5 (JWT stateless auth, RBAC, dynamic QR, GPS geofencing, MySQL JPA, AES-256-GCM media encryption)
- **`ai-service/`** — Python + FastAPI (InsightFace ArcFace face recognition & liveness, OpenCV anti-spoofing, Resemblyzer speaker verification, `ffmpeg`)

> **Live App:** [verify-x-snowy.vercel.app](https://verify-x-snowy.vercel.app) · **Backend API:** [verifyx-backend-7elq.onrender.com](https://verifyx-backend-7elq.onrender.com) · **License:** [MIT](./LICENSE)

---

## Table of Contents

1. [The Problem VerifyX Solves](#the-problem-verifyx-solves)
2. [Real-World Industries & Use Cases](#real-world-industries--use-cases)
3. [System Architecture](#system-architecture)
4. [End-to-End Verification Pipeline](#end-to-end-verification-pipeline)
5. [Complete Repository File Structure](#complete-repository-file-structure)
6. [How All Files Connect Internally](#how-all-files-connect-internally)
7. [Deep Dive: AI Microservice (`ai-service/`)](#deep-dive-ai-microservice-ai-service)
8. [Verification Thresholds & Security Controls](#verification-thresholds--security-controls)
9. [Database Schema Overview](#database-schema-overview)
10. [API Endpoint Reference](#api-endpoint-reference)
11. [Running Locally](#running-locally)
12. [Zero-Cost Cloud Deployment](#zero-cost-cloud-deployment)
13. [Environment Variables Reference](#environment-variables-reference)
14. [Documentation (`PROJECT_GUIDE.pdf`)](#documentation-project_guidepdf)
15. [License](#license)

---

## The Problem VerifyX Solves

Traditional attendance systems fail against modern spoofing:

| Attack / Pain Point | How Traditional Systems Fail | How VerifyX Stops It |
| :--- | :--- | :--- |
| **Static QR Sharing** | A student snaps a photo and sends it on WhatsApp | **HMAC-SHA256 rotating QR token** (short TTL, unique per-session secret key) |
| **Remote Check-In** | Absent students scan from dorms or outside campus | **Haversine GPS geofencing** (default 30 m radius from teacher's live coordinates) |
| **Printed Photo / Phone Screen Spoof** | Holding up a photo or phone screen tricks basic face match | **2-frame directional head-turn liveness** (`LEFT` / `RIGHT` yaw delta) + **OpenCV passive anti-spoof** (FFT moiré, glare, sharpness, blue backlight cast) + optional MiniFASNet ONNX model |
| **Voice Note Replay** | Playing a friend's pre-recorded audio clip | **Random 4-digit spoken passphrase** issued per QR scan + **Resemblyzer** speaker verification |
| **Account Sharing on One Phone** | Logging out and marking attendance for a friend | **Device binding** (`registeredDeviceId` locked per student, Admin reset supported) |
| **Fake Admin Signups** | Anyone registers with `role=ADMIN` | **Single designated Admin Gmail lock** enforced in Auth, JWT filter, and UI |
| **No Accountability for Late Arrivals** | Present after 40 min counts the same as on time | **Grace period (`lateAfterMinutes`)** automatically classifies late check-ins as `LATE` |
| **Unverified Biometric Changes** | Students overwrite face/voice data freely | **Admin-approved biometric update requests** with encrypted side-by-side Old vs. New media preview |
| **Privacy & Audit Gaps** | Raw photos/audio stored insecurely or failures lost | **AES-256-GCM encryption at rest**, 30-day scheduled cleanup, and complete `failed_attendance_attempts` audit logging |

---

## Real-World Industries & Use Cases

- **Education (Schools, Colleges & Universities)** — Lecture attendance, lab check-ins, automated **75% attendance shortage warnings**, late tracking, and department CSV reports.
- **Corporate & Hybrid Workforces** — Geo-verified shift check-ins and tamper-proof clock-in/out for offices, co-working spaces, and field sales teams.
- **Construction, Logistics & Manufacturing** — Site-bounded worker verification across distributed sites without expensive dedicated biometric hardware.
- **Healthcare & Hospitals** — Nurse, doctor, and resident shift verification with strict role-based audit trails.
- **Exams, Labs & Certification Centers** — High-assurance candidate identity verification combining face liveness, voiceprint, and physical proximity.
- **Events, Seminars & Government Training** — Fast mobile QR + biometric attendance for funded programs, workshops, and compliance-audited sessions.

---

## System Architecture

VerifyX intentionally separates **business logic/security/database** (Spring Boot) from **AI/ML inference** (Python FastAPI):
- Spring Boot excels at JWT security, transactional JPA persistence, scheduling, and role-based APIs.
- Python FastAPI integrates natively with PyTorch, ONNX Runtime, InsightFace, OpenCV, and Resemblyzer without bloating the JVM.

```mermaid
flowchart LR
    U["Student / Teacher / Admin Browser"] --> FE["Frontend: React 18 + Vite 6 (Vercel HTTPS)"]
    FE -- "HTTPS REST + JWT + Multipart" --> BE["Backend: Spring Boot 3.4.5 (Render Docker)"]
    BE -- "JDBC (TLS)" --> DB[("MySQL 8.4 (Aiven)")]
    BE -- "AES-256-GCM Encrypted Media" --> FS[("Local / Ephemeral Disk Storage")]
    BE -- "Multipart HTTP (RestClient)" --> AI["AI Service: FastAPI (Python)"]
    AI --> FACE["InsightFace (ArcFace) + OpenCV Anti-Spoof"]
    AI --> VOICE["Resemblyzer + ffmpeg (16 kHz Mono WAV)"]
```

### Live Free-Tier Production Topology
- **Frontend:** Vercel (`https://verify-x-snowy.vercel.app`) — automatic HTTPS (required for browser `getUserMedia`, `MediaRecorder`, and `geolocation` APIs on mobile devices).
- **Backend:** Render Web Service (Docker, Java 17 JRE, `-Xmx320m -Xms128m`).
- **Database:** Aiven for MySQL 8.4 (TLS required, Hibernate `ddl-auto=update`).
- **AI Service:** FastAPI (`uvicorn` on port `8000`) connected via Cloudflare Tunnel (`AI_SERVICE_URL`).

---

## End-to-End Verification Pipeline

Every check below must pass before a row is written to `attendance`:

```mermaid
sequenceDiagram
    participant T as Teacher (React)
    participant S as Student (React)
    participant B as Spring Boot Backend
    participant A as Python FastAPI AI
    participant D as MySQL DB

    T->>B: POST /api/sessions/start (lat, lng, radiusMeters, lateAfterMinutes)
    B->>D: Save ClassSession with random qrSecretKey
    loop Rotating QR Refresh
        T->>B: GET /api/sessions/{id}/qr-token
        B-->>T: sessionId.timestamp.hmacSignature
    end

    S->>B: POST /api/attendance/validate-qr (qrToken, studentLat, studentLng)
    B->>B: Verify HMAC signature + TTL + duplicate check + Haversine distance
    B-->>S: 2-min verificationToken + random 4-digit passphrase + LEFT/RIGHT direction

    S->>S: Capture 2 continuous live camera frames + 4s voice clip
    S->>B: POST /api/attendance/mark (verificationToken, faceImage, faceImage2, voiceAudio)
    B->>A: POST /face/verify-liveness (frame1, frame2, storedEmbedding, expectedDirection)
    A-->>B: match, score, livenessPassed, spoofDetected, spoofReasons, yawDelta
    B->>A: POST /voice/verify (voiceAudio, storedEmbedding)
    A-->>B: match, score, threshold

    alt All checks pass
        B->>D: Insert Attendance (PRESENT or LATE)
        B-->>S: 201 Created — PASS + scores
    else Any check fails
        B->>D: Insert FailedAttendanceAttempt (stage, reason, distance, scores)
        B-->>S: 4xx/5xx — FAIL + exact reason
    end
```

---

## Complete Repository File Structure

```text
VerifyX/
├── README.md                                  # Full project overview, architecture & setup guide
├── LICENSE                                    # MIT License
├── PROJECT_GUIDE.md                           # Master step-by-step learning & viva guide
├── PROJECT_GUIDE.pdf                          # Compiled PDF version of PROJECT_GUIDE.md
├── update_pdf.py                              # Compiles PROJECT_GUIDE.md -> PROJECT_GUIDE.pdf (markdown2 + reportlab)
├── .gitignore                                 # Excludes venv, target, uploads, node_modules, .env
│
├── ai-service/                                # Python FastAPI AI/ML microservice
│   ├── Dockerfile                             # Python 3.10-slim + ffmpeg + OpenCV + InsightFace + PyTorch + Resemblyzer
│   ├── requirements.txt                       # Python dependencies
│   ├── README.md                              # AI service quick guide
│   ├── main.py                                # FastAPI routes (/health, /face/*, /voice/*)
│   ├── face_service.py                        # InsightFace ArcFace embeddings, cosine similarity, liveness & anti-spoof
│   ├── voice_service.py                       # ffmpeg normalization + Resemblyzer speaker embeddings & cosine verify
│   ├── test_face_api.py                       # FastAPI TestClient smoke tests for face endpoints
│   └── test_voice_api.py                      # FastAPI TestClient smoke tests for voice endpoints
│
├── backend/                                   # Java 17 / Spring Boot 3.4.5 REST API
│   ├── Dockerfile                             # Multi-stage Maven build -> lightweight JRE 17 runtime
│   ├── pom.xml                                # Spring Boot, Security, JPA, MySQL, jjwt 0.12.6
│   ├── README.md                              # Backend quick guide
│   └── src/
│       ├── main/resources/
│       │   └── application.properties         # Env-driven DB, JWT, CORS, AI URL, Admin email, media retention config
│       ├── main/java/com/attendance/
│       │   ├── AiAttendanceApplication.java   # Spring Boot entry point (+ scheduling)
│       │   ├── client/
│       │   │   └── AiServiceClient.java       # RestClient HTTP bridge to Python FastAPI + error mapping
│       │   ├── controller/
│       │   │   ├── AuthController.java        # /api/auth/register, /api/auth/login
│       │   │   ├── SessionController.java     # /api/sessions/** (start, end, qr-token, attendance, manual-mark, failed-attempts)
│       │   │   ├── AttendanceController.java  # /api/attendance/** (validate-qr, mark, my-history)
│       │   │   ├── EnrollmentController.java  # /api/enroll/** (face, voice, status, update requests)
│       │   │   ├── AdminController.java       # /api/admin/** (overview, CRUD, biometric approvals, media preview, resets)
│       │   │   └── HealthController.java      # /api/health/ai (Java -> Python bridge check)
│       │   ├── service/
│       │   │   ├── AuthService.java           # BCrypt auth, JWT issuance, single admin Gmail lock, device binding
│       │   │   ├── SessionService.java        # Session lifecycle, rotating QR, live roster, manual override
│       │   │   ├── AttendanceService.java     # QR/GPS check, AI liveness+voice orchestration, failure audit, <75% history
│       │   │   ├── EnrollmentService.java     # Direct enroll vs. PENDING update request + similarity scoring
│       │   │   ├── BiometricMediaStorage.java # AES-256-GCM encrypted media persistence + 30-day cleanup scheduler
│       │   │   └── AdminService.java          # Full CRUD, biometric/device resets, approve/reject updates, media streaming
│       │   ├── security/
│       │   │   ├── SecurityConfig.java        # Stateless filter chain, RBAC rules, dynamic CORS
│       │   │   ├── JwtService.java            # JWT signing, parsing & role claims
│       │   │   ├── JwtAuthenticationFilter.java # Bearer token extraction + admin email verification
│       │   │   ├── QrTokenService.java        # HMAC rotating QR + 2-min verificationToken + passphrase & liveness direction
│       │   │   └── CustomUserDetailsService.java
│       │   ├── entity/
│       │   │   ├── User.java                  # Users + JSON embeddings + media paths + registeredDeviceId
│       │   │   ├── Role.java                  # STUDENT, TEACHER, ADMIN
│       │   │   ├── ClassSession.java          # Teacher GPS, radiusMeters, lateAfterMinutes, qrSecretKey
│       │   │   ├── Attendance.java            # Status, scores, distance, manualOverride, passphraseUsed
│       │   │   ├── AttendanceStatus.java      # PRESENT, LATE, PENDING, REJECTED
│       │   │   ├── FailedAttendanceAttempt.java # Failed attempt stage, reason & diagnostic scores
│       │   │   └── BiometricUpdateRequest.java  # Pending/approved/rejected face or voice update requests
│       │   ├── repository/                    # Spring Data JPA repositories for all entities
│       │   ├── dto/                           # Immutable request/response Java records
│       │   ├── exception/
│       │   │   ├── ApiException.java
│       │   │   └── GlobalExceptionHandler.java # Clean JSON errors (400/401/403/409/413/502/503/500 + logging)
│       │   └── util/
│       │       └── GeoUtils.java              # Haversine great-circle distance formula (meters)
│       └── test/java/com/attendance/          # 22 unit & integration tests (JWT, Security, QR/GPS, Health, Geo)
│
└── frontend/                                  # React 18 + Vite 6 SPA
    ├── vercel.json                            # SPA rewrite rule so direct /admin, /teacher routes never 404
    ├── vite.config.js                         # Dev server (:5173) + /api proxy to :8080
    ├── package.json                           # React, React Router, html5-qrcode, qrcode
    ├── index.html
    └── src/
        ├── main.jsx                           # React root mount
        ├── App.jsx                            # BrowserRouter + role-based protected routes
        ├── api.js                             # apiUrl(), apiJson(), apiMultipart(), getCurrentPosition()
        ├── auth.js                            # JWT localStorage helpers + persistent browser deviceId
        ├── index.css                          # Token-driven Dark/Light design system, animations, responsive layout
        ├── assets/                            # 3D hero images, transparent scanner graphic, teacher beacon videos
        ├── components/
        │   ├── Navbar.jsx                     # Verifyx brand logo, role nav links, theme toggle, logout
        │   └── BiometricCapture.jsx           # SelfieCapture, auto-timed 2-frame LivenessCapture, 4s VoiceRecorder
        └── pages/
            ├── AuthPage.jsx                   # Hero landing + blurred Login/Register popup modal
            ├── StudentAttendancePage.jsx      # 3-step check-in: QR/GPS -> Liveness/Voice -> PASS/FAIL card
            ├── StudentEnrollPage.jsx          # Initial enrollment & biometric update request workflow
            ├── StudentHistoryPage.jsx         # Overall & per-subject attendance + <75% shortage warnings
            ├── TeacherDashboard.jsx           # Session launcher, live rotating QR, attendance/failures/override tabs, CSV
            └── AdminDashboard.jsx             # Executive control panel: KPIs, bio approvals (Old vs New), full CRUD, CSV
```

---

## How All Files Connect Internally

1. **Frontend → Backend**
   - Every page calls `apiJson()` or `apiMultipart()` from `frontend/src/api.js`.
   - `api.js` resolves `VITE_API_BASE_URL` (empty locally so `vite.config.js` proxies `/api` → `http://localhost:8080`; set to the live Render URL in production).
   - `auth.js` stores the JWT and a stable `deviceId`; `api.js` attaches `Authorization: Bearer <token>` on every request.
   - `AdminDashboard.jsx`'s `AuthMediaPreview` calls `apiUrl(url)` with the Bearer token to stream decrypted preview images/audio from `/api/admin/**`.
2. **Backend Request Lifecycle**
   - `JwtAuthenticationFilter` validates the JWT signature, expiry, role claim, and single-admin email lock.
   - `SecurityConfig` enforces RBAC per route (`/api/admin/**` → `ADMIN`, `/api/sessions/**` → `TEACHER`, `/api/attendance/**` & `/api/enroll/**` → `STUDENT`) and dynamic CORS via `CORS_ALLOWED_ORIGINS`.
   - **Controllers** delegate cleanly to **Services**, which use **Repositories** (MySQL), **QrTokenService**, **GeoUtils**, **BiometricMediaStorage**, and **AiServiceClient**.
   - Any error (including an unreachable AI service or invalid multipart upload) is translated by `GlobalExceptionHandler` into structured JSON `{ timestamp, status, error }`.
3. **Backend → AI Service**
   - `AiServiceClient.java` uses Spring `RestClient` to send `multipart/form-data` payloads to `AI_SERVICE_URL` (`POST /face/enroll`, `/face/verify`, `/face/verify-liveness`, `/voice/enroll`, `/voice/verify`).
   - `ResourceAccessException` maps cleanly to **`503 SERVICE_UNAVAILABLE`** so outages are obvious immediately.
   - Embeddings are returned as JSON float arrays and stored in `users.face_embedding` / `users.voice_embedding` (`TEXT`) — **raw photos/audio are never required for matching**.

---

## Deep Dive: AI Microservice (`ai-service/`)

### Face Recognition, Liveness & Anti-Spoofing (`face_service.py`)
- Uses **InsightFace (`buffalo_sc` / ArcFace)** on CPU via ONNX Runtime.
- Enforces **exactly 1 face** per image (clean `400` errors for zero faces or multiple faces).
- Computes **Cosine Similarity** between live and stored embedding vectors.
- **2-Frame Directional Liveness:** Compares normalized nose-to-eye horizontal offset (`yaw_ratio`) across Frame 1 (straight) and Frame 2 (turned `LEFT` or `RIGHT` as issued in `verificationToken`). Both frames must match the enrolled student's identity **and** show sufficient head movement.
- **Passive Anti-Spoofing:** Combines OpenCV heuristics:
  - FFT high-frequency **moiré** detection (OLED/LCD pixel grids)
  - Specular **screen glare** reflection ratio
  - Laplacian **micro-sharpness / recapture** blur check
  - **Blue backlight color cast** bias on skin region
  - Optional **MiniFASNet ONNX** hook (`ai-service/models/minifasnet.onnx`) if present on disk.

### Speaker Verification (`voice_service.py`)
- Normalizes any browser audio format (`.webm`, `.ogg`, `.m4a`, `.wav`) via **`ffmpeg`** to **16 kHz mono PCM WAV**.
- Rejects silent or too-short clips (`< 0.4 s`).
- Extracts a **256-dimensional speaker voiceprint** using **Resemblyzer (`VoiceEncoder`)** and compares with the stored embedding via Cosine Similarity.

---

## Verification Thresholds & Security Controls

| Control | Default Value | Environment Variable |
| :--- | :--- | :--- |
| Face Match Cosine Similarity | `>= 0.45` *(both Frame 1 & Frame 2)* | `FACE_MATCH_THRESHOLD` |
| Voice Match Cosine Similarity | `>= 0.60` | `VOICE_MATCH_THRESHOLD` |
| Head-Turn Liveness Yaw Delta | `>= 0.12` | `LIVENESS_YAW_DELTA_THRESHOLD` |
| Screen/Print Anti-Spoof Limit | `< 0.60` *(≥ `0.60` rejected)* | `SPOOF_SCORE_THRESHOLD` |
| Default Geofence Radius | `30 m` *(configurable per session)* | Request payload |
| Default Late Grace Period | `10 min` *(configurable per session)* | Request payload |
| Biometric Preview Retention | `30 days` *(auto-deleted by scheduler)* | `MEDIA_RETENTION_DAYS` |
| QR Token TTL | `35 s` *(testing)* — set to `15 s` in strict prod | `QrTokenService.java` |
| Verification Token TTL | `120 s` (`2 min`) | `QrTokenService.java` |

---

## Database Schema Overview

Hibernate (`ddl-auto=update`) manages 5 MySQL tables:

| Table | Purpose |
| :--- | :--- |
| `users` | Accounts, BCrypt password hash, role (`STUDENT`/`TEACHER`/`ADMIN`), `face_embedding`, `voice_embedding`, encrypted preview paths, `registered_device_id` |
| `class_sessions` | Subject, teacher ID, teacher GPS (`teacher_lat`, `teacher_lng`), `radius_meters`, `late_after_minutes`, `qr_secret_key`, `active`, `created_at` |
| `attendance` | Verified check-ins (unique per `session_id + student_id`), `status` (`PRESENT`/`LATE`), `distance_meters`, `face_score`, `voice_score`, `manual_override`, `override_reason`, `passphrase_used` |
| `failed_attendance_attempts` | Audit log of every rejected scan/verification with `stage` (`QR`, `GPS`, `DUPLICATE`, `SPOOF`, `LIVENESS`, `FACE`, `VOICE`, `AI_ERROR`), `reason`, and diagnostic scores |
| `biometric_update_requests` | Pending/approved/rejected face or voice update requests with encrypted new media path, reason, similarity to existing embedding, and admin reviewer notes |

---

## API Endpoint Reference

| Area | Method | Endpoint | Role | Description |
| :--- | :--- | :--- | :--- | :--- |
| **Auth** | `POST` | `/api/auth/register` | Public | Register account (single Admin Gmail locked) |
| **Auth** | `POST` | `/api/auth/login` | Public | Login & receive JWT (student device binding enforced) |
| **Health** | `GET` | `/api/health/ai` | Public | Checks Spring Boot → FastAPI connectivity |
| **Sessions** | `POST` | `/api/sessions/start` | `TEACHER` | Start session with GPS, radius & late grace period |
| **Sessions** | `POST` | `/api/sessions/{id}/end` | `TEACHER` | Close active session |
| **Sessions** | `GET` | `/api/sessions/{id}/qr-token` | `TEACHER` | Fetch rotating HMAC-signed QR token |
| **Sessions** | `GET` | `/api/sessions/{id}/attendance` | `TEACHER` | Live attendance roster with scores |
| **Sessions** | `GET` | `/api/sessions/{id}/failed-attempts` | `TEACHER` | Flagged/rejected attempts for the session |
| **Sessions** | `POST` | `/api/sessions/{id}/manual-mark` | `TEACHER` | Manual override with mandatory reason |
| **Attendance** | `POST` | `/api/attendance/validate-qr` | `STUDENT` | Validate QR + GPS → issue 2-min `verificationToken` |
| **Attendance** | `POST` | `/api/attendance/mark` | `STUDENT` | Submit 2 live face frames + voice clip |
| **Attendance** | `GET` | `/api/attendance/my-history` | `STUDENT` | Overall & per-subject attendance + `<75%` warning |
| **Enrollment** | `POST` | `/api/enroll/face` | `STUDENT` | Enroll face or submit update request for Admin review |
| **Enrollment** | `POST` | `/api/enroll/voice` | `STUDENT` | Enroll voice or submit update request for Admin review |
| **Enrollment** | `GET` | `/api/enroll/status` | `STUDENT` | Enrollment status & update request history |
| **Admin** | `GET/POST/PUT/DELETE` | `/api/admin/**` | `ADMIN` | Department overview, full CRUD, bio/device resets, approve/reject biometric requests & decrypted media preview |

---

## Running Locally

### Prerequisites
- **Java 17+** (or OpenJDK 21 with `JAVA_HOME`) & **Maven**
- **MySQL 8+** running locally (`ai_attendance` database)
- **Python 3.9–3.11** & **`ffmpeg`** (`brew install ffmpeg`)
- **Node.js 18+** & **npm**

### 1. Start AI Service (Terminal 1)
```bash
ai-service/.venv/bin/uvicorn main:app --app-dir ai-service --host 0.0.0.0 --port 8000 --reload
```

### 2. Start Backend (Terminal 2)
```bash
cd backend
export DB_PASSWORD="your_mysql_password"
mvn spring-boot:run
```

### 3. Start Frontend (Terminal 3)
```bash
cd frontend
npm install
npm run dev
```

Open `http://localhost:5173`. Run backend tests anytime with `mvn -o -f backend/pom.xml test`.

---

## Zero-Cost Cloud Deployment

- **MySQL:** Aiven for MySQL (Free/Developer trial) → JDBC URL with `sslMode=REQUIRED`.
- **Backend (`backend/`):** Render Free Web Service (Docker, root dir `backend`, `backend/Dockerfile`).
- **Frontend (`frontend/`):** Vercel Hobby Free (root dir `frontend`, Vite, `VITE_API_BASE_URL` set to Render URL, `frontend/vercel.json` handles SPA routing).
- **AI Service (`ai-service/`):** Run locally with `cloudflared tunnel --protocol http2 --url http://localhost:8000` (no credit card needed) and point Render's `AI_SERVICE_URL` to the tunnel URL — or deploy `ai-service/Dockerfile` to any 2 GB+ RAM VM (e.g., Oracle Cloud Always Free).

---

## Environment Variables Reference

### Backend (`backend/`)
| Variable | Purpose |
| :--- | :--- |
| `PORT` | HTTP server port (default `8080`) |
| `DB_URL` | JDBC MySQL connection URL |
| `DB_USERNAME` | Database username |
| `DB_PASSWORD` | Database password |
| `JWT_SECRET` | Strong 256-bit Base64 secret (`openssl rand -base64 32`) |
| `ADMIN_EMAIL` | Single allowed Admin Gmail address (default `admin@gmail.com`) |
| `AI_SERVICE_URL` | Base URL of FastAPI microservice |
| `CORS_ALLOWED_ORIGINS` | Comma-separated allowed frontend origins |
| `MEDIA_UPLOAD_DIR` | Directory for encrypted biometric previews (default `uploads/biometrics`) |
| `MEDIA_RETENTION_DAYS` | Retention period before scheduled deletion (default `30`) |
| `MEDIA_ENCRYPTION_KEY` | Optional dedicated key for AES-256-GCM encryption |

### Frontend (`frontend/`)
| Variable | Purpose |
| :--- | :--- |
| `VITE_API_BASE_URL` | Backend base URL (leave blank locally to use Vite proxy) |

---

## Documentation (`PROJECT_GUIDE.pdf`)

Full beginner-friendly architecture explanations, analogies, step-by-step walkthroughs, and viva/interview Q&A live in [`PROJECT_GUIDE.md`](./PROJECT_GUIDE.md) and compiled [`PROJECT_GUIDE.pdf`](./PROJECT_GUIDE.pdf). Regenerate the PDF anytime with:

```bash
python3 update_pdf.py
```

---

## License

This project is licensed under the **MIT License** — see the [LICENSE](./LICENSE) file for full details.
