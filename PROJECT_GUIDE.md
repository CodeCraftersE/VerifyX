# AI Attendance System — Project Guide

This document is the living master guide for our end-to-end **AI Attendance System**. Every major milestone will be appended here and compiled into `PROJECT_GUIDE.pdf` using `update_pdf.py`.

## System Overview

| Service | Directory | Tech Stack | Role |
| --- | --- | --- | --- |
| Backend API | `backend/` | Java 17 + Spring Boot 3 | Auth, dynamic QR codes, GPS proximity checks, database persistence, orchestration |
| AI Service | `ai-service/` | Python + FastAPI | Face recognition and voice verification |
| Frontend App | `frontend/` | React + Vite | Mobile-friendly student scanner and teacher dashboard |

---

## Step 1: Project Architecture

### 1. Why We Separate Spring Boot from Python FastAPI

Instead of cramming everything into a single application, we split the backend responsibilities into two specialized services:

1. **Right Tool for Each Job**
   - **Spring Boot (Java 17)** excels at enterprise web engineering: strong typing, mature security (JWT, RBAC), transactional database management, scheduling rotating QR tokens, and handling high-concurrency REST requests cleanly.
   - **FastAPI (Python)** excels at AI/ML: virtually every modern computer-vision and audio-verification library (OpenCV, PyTorch, FaceNet/InsightFace, SpeechBrain, Librosa) is built Python-first.

2. **Independent Scaling & Resource Isolation**
   - Face and voice verification are CPU/GPU-heavy operations. If a burst of 120 students scans the QR code at the same time, we can scale up extra `ai-service` workers without touching the Spring Boot server or risking database connection exhaustion.

3. **Fault Isolation & Maintainability**
   - If an AI model crashes, runs out of memory, or needs to be swapped for a newer model version, the core Spring Boot API stays online. Teachers can still view rosters, manage sessions, and log manual overrides.

4. **Clear Security Boundary**
   - Only `backend/` talks to the primary database and manages user credentials/tokens. The `ai-service/` stays internal and stateless: it receives media + reference data, returns similarity/confidence scores, and forgets the request.

5. **Clean Team Workflow**
   - Backend, AI/ML, and Frontend work can evolve independently as long as each service respects its documented HTTP/JSON contract.

---

### 2. Complete Request Flow (Student → React → Spring Boot → FastAPI → Database)

Here is what happens end-to-end when a student marks attendance for a live class:

```text
+-------------+      +-------------+      +------------------+      +-----------------+      +------------+
|   Student   | ---> | React + Vite| ---> |   Spring Boot 3  | ---> | Python FastAPI  |      |  Database  |
|  (Browser)  | <--- |  (Frontend) | <--- |    (Backend)     | <--- |  (AI Service)   |      |            |
+-------------+      +-------------+      +------------------+      +-----------------+      +------------+
                                                   |                                                ^
                                                   |------------- read/write records ---------------|
```

**Step-by-step walkthrough:**

1. **Student Opens Scanner (Student → React)**
   - The student opens the mobile-friendly React web app, logs in, and taps **Mark Attendance**.
   - They scan the teacher's live **dynamic QR code** (which rotates every few seconds so screenshots expire quickly).
   - The browser prompts for and captures:
     - Current **GPS coordinates** (latitude, longitude, accuracy)
     - A live **selfie photo** (camera)
     - A short **spoken passphrase** (microphone)

2. **Frontend Submits Verification Bundle (React → Spring Boot)**
   - React sends the student's JWT auth token, scanned QR token, GPS coordinates, face image, and voice clip over HTTPS to a Spring Boot endpoint (e.g., `POST /api/attendance/verify`).

3. **Core Business & Security Checks (Spring Boot → Database)**
   - Before spending expensive AI compute, Spring Boot checks the fast, deterministic rules first:
     - Is the **JWT valid** and does the user have the `STUDENT` role?
     - Is the **dynamic QR token** genuine, unexpired, and tied to an active class session?
     - Is the student enrolled in that class and **not already marked present**?
     - Are the **GPS coordinates** inside the classroom's allowed radius (geofence)?
   - If any of these fail, Spring Boot rejects the request immediately and returns a clear error message.

4. **Biometric Verification Request (Spring Boot → FastAPI)**
   - Once the business checks pass, Spring Boot fetches the student's enrolled reference embeddings (or reference metadata) from the database and calls the internal FastAPI endpoint (e.g., `POST /internal/verify-biometrics`) with:
     - Live selfie + enrolled face reference
     - Live voice clip + enrolled voice reference

5. **AI Inference & Scoring (Inside FastAPI)**
   - FastAPI detects the face, computes a numeric vector (embedding), and compares it against the enrolled face embedding.
   - FastAPI processes the voice clip, computes a voice embedding, and compares it against the enrolled voice embedding.
   - It returns structured confidence scores (for example: `face_match: true, face_score: 0.91, voice_match: true, voice_score: 0.87`) back to Spring Boot.

6. **Final Decision & Persistence (Spring Boot → Database)**
   - Spring Boot applies its configured acceptance thresholds (e.g., both face and voice scores meet the minimum bar).
   - It writes the immutable attendance record (student, session, timestamp, QR validity, GPS distance, face score, voice score, final status) to the database.

7. **Instant Feedback (Spring Boot → React → Student)**
   - Spring Boot responds with the final result (`PRESENT` or `VERIFICATION_FAILED` with a reason).
   - React updates the student's screen immediately, and the Teacher Dashboard reflects the new check-in in real time.

> **Why validate QR and GPS before calling FastAPI?**
> Checking a token and computing GPS distance takes less than a millisecond and costs almost nothing. Rejecting invalid or out-of-range requests early protects the AI service from wasted compute and keeps check-in times snappy.

---

### 3. A Simple Analogy (Zero AI/ML Background Needed)

Think of the AI Attendance System like a **secure museum entrance with a front-desk clerk and a specialist authenticator**:

- **Student** = A visitor trying to enter the museum.
- **React Frontend** = The self-service kiosk at the door where the visitor shows their ticket, shares their phone location, takes a quick photo, and says a short phrase.
- **Spring Boot Backend** = The **front-desk clerk** who runs the rules. They check: *"Is your ID valid? Is this ticket real and not expired? Are you actually standing at this building? Let me check our ledger."*
- **Python FastAPI (AI Service)** = The **specialist handwriting/face expert** sitting in the back office. The clerk doesn't do forensic analysis themselves—they hand the photo and voice clip to the specialist, who replies with a confidence report: *"91% match on the face, 87% match on the voice."*
- **Database** = The **locked museum ledger** where only the front-desk clerk is allowed to read and write official entry logs.

Even if the specialist takes a moment to inspect a photo or is temporarily replaced with a sharper expert, the front-desk clerk still controls the door, enforces the rules, and keeps the ledger accurate. That clean division of labor is why separating `backend/` and `ai-service/` works so well.

---

## Step 2: Authentication, Authorization & Database Schema

In this step we built the Spring Boot 3 backend (`backend/`) with **MySQL** persistence (`mysql-connector-j`), **Spring Data JPA** entities, **BCrypt** password hashing, **JWT** stateless authentication with role claims, and role-based access control (**RBAC**).

### 1. Database Schema (MySQL)

All three entities are mapped directly to MySQL tables via Hibernate (`spring.jpa.hibernate.ddl-auto=update`):

| Table / Entity | Key Columns | Purpose |
| --- | --- | --- |
| `users` (`User`) | `id`, `name`, `email` (unique), `password_hash`, `role` (`STUDENT`/`TEACHER`/`ADMIN`), `face_embedding` (`TEXT`), `voice_embedding` (`TEXT`) | Stores accounts, BCrypt password hashes, roles, and biometric embeddings |
| `class_sessions` (`ClassSession`) | `id`, `teacher_id`, `subject`, `teacher_lat`, `teacher_lng`, `radius_meters`, `qr_secret_key`, `active`, `created_at` | Represents a live or ended class session with geofence & QR secret |
| `attendance` (`Attendance`) | `id`, `session_id`, `student_id`, `status`, `distance_meters`, `face_score`, `voice_score`, `marked_at` | Stores each student's verified attendance record (unique per `session_id` + `student_id`) |

**Environment-based MySQL config (`backend/src/main/resources/application.properties`):**

```properties
spring.datasource.url=jdbc:mysql://localhost:3306/ai_attendance?useSSL=false&serverTimezone=UTC&allowPublicKeyRetrieval=true
spring.datasource.username=root
spring.datasource.password=${DB_PASSWORD:CHANGE_ME}

spring.jpa.hibernate.ddl-auto=update
spring.jpa.show-sql=true
spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.MySQLDialect
```

The password is never hardcoded into source control—set `DB_PASSWORD` (and `JWT_SECRET` in production) as environment variables before running the server.

---

### 2. How JWT Stateless Authentication Works (Step by Step)

A **JWT (JSON Web Token)** is a compact, cryptographically signed string containing three Base64URL-encoded parts: `Header.Payload.Signature`.

1. **Registration (`POST /api/auth/register`)**
   - The user submits `name`, `email`, `password`, `role`, and optional `faceEmbedding` / `voiceEmbedding`.
   - Spring Boot hashes the raw password with **BCrypt** (salted, one-way adaptive hash) and saves `passwordHash` in MySQL—never the plaintext password.
   - The server immediately signs and returns a JWT containing `sub` (email), `userId`, `role`, `iat` (issued at), and `exp` (expiration).

2. **Login (`POST /api/auth/login`)**
   - Spring Security's `AuthenticationManager` fetches the user by email and compares the submitted password against the stored BCrypt hash.
   - On success, `JwtService` generates a signed JWT with HMAC-SHA256 using `app.jwt.secret`.

3. **Client Stores & Sends the Token**
   - On every protected request, React sends the header:
     ```http
     Authorization: Bearer <jwt_token>
     ```

4. **Server Verifies the Token (`JwtAuthenticationFilter`)**
   - Because `SessionCreationPolicy.STATELESS` is enabled, Spring Boot does **not** store HTTP sessions in server memory.
   - On each request, `JwtAuthenticationFilter` verifies the cryptographic signature, checks that the token is unexpired, extracts `email` and `role`, and populates Spring Security's `SecurityContextHolder` for that single request.

5. **Tamper Protection**
   - If someone edits the payload (for example, changing `"role": "STUDENT"` to `"role": "TEACHER"`), the signature no longer matches the server's secret key. The token is rejected with **401 Unauthorized**.

---

### 3. Authentication vs. Authorization

| Concept | Question It Answers | Example in Our System | Failure Status |
| --- | --- | --- | --- |
| **Authentication (AuthN)** | *Who are you?* | Validating email + BCrypt password on `/api/auth/login`, and verifying the JWT signature on each request | `401 Unauthorized` |
| **Authorization (AuthZ)** | *What are you allowed to do?* | Checking the `role` claim: only `TEACHER` can call `POST /api/sessions/start` or `/end`; only `STUDENT` can call `POST /api/attendance/mark` | `403 Forbidden` |

We enforce Authorization in two layers (defense in depth):
1. URL-level rules inside `SecurityConfig` (`hasRole("TEACHER")`, `hasRole("STUDENT")`).
2. Method-level annotations on controllers (`@PreAuthorize("hasRole('TEACHER')")`, `@PreAuthorize("hasRole('STUDENT')")`).

---

### 4. Why `faceEmbedding` and `voiceEmbedding` Are Stored as JSON Text Arrays (Not Raw Media)

Instead of saving raw `.jpg` selfies or `.wav` voice recordings in MySQL:

1. **Privacy & Security:** A biometric embedding is a one-way mathematical summary (e.g., `[0.012, -0.443, 0.891, ...]`). If the database were ever leaked, attackers cannot easily reconstruct the student's actual photo or voice from the vector.
2. **Storage Efficiency:** A raw selfie + voice clip can take 2–10 MB per student. A 128- or 512-number JSON array takes only a few kilobytes—thousands of times smaller.
3. **Speed of Verification:** Comparing two numeric vectors (cosine similarity / Euclidean distance) takes less than a millisecond, whereas re-running feature extraction on stored raw media every time wastes CPU/GPU compute.
4. **Database Simplicity:** Storing JSON text arrays directly in `TEXT` columns works cleanly in MySQL without requiring external blob storage (like S3) during early development.

---

### 5. Viva / Interview Q&A (Step 2)

1. **Q: Why use BCrypt instead of SHA-256 or MD5 for passwords?**
   - **A:** MD5 and SHA-256 are designed to be ultra-fast, making brute-force/rainbow-table attacks easy. BCrypt is intentionally slow (adaptive cost factor) and automatically generates a unique random salt per password.

2. **Q: What does "stateless" mean in JWT authentication?**
   - **A:** The server does not keep a session table or login state in RAM. Every request carries its own signed proof of identity (`Authorization: Bearer <token>`), making it easy to scale horizontally across multiple Spring Boot instances.

3. **Q: Why can't a student simply decode their JWT and change `STUDENT` to `TEACHER`?**
   - **A:** JWTs are Base64URL-encoded (readable), **not** encrypted—so integrity comes from the cryptographic **signature**. Without the server's secret key (`JWT_SECRET`), any modification invalidates the signature and is rejected with `401 Unauthorized`.

4. **Q: What is the difference between `401 Unauthorized` and `403 Forbidden`?**
   - **A:** `401` means *"I don't know who you are"* (missing, expired, or invalid JWT). `403` means *"I know who you are, but your role isn't allowed to perform this action"* (e.g., a `STUDENT` trying to start a class session).

5. **Q: Why keep `uniqueConstraints = @UniqueConstraint(columnNames = {"session_id", "student_id"})` on `Attendance`?**
   - **A:** Even if a student double-taps the submit button or sends two simultaneous requests, the database itself guarantees a student can only have one attendance row per session.

6. **Q: Why store `passwordHash` instead of `password`, and why use `DB_PASSWORD` as an environment variable?**
   - **A:** Plaintext passwords are never stored in databases. Reading `DB_PASSWORD` and `JWT_SECRET` from environment variables keeps credentials out of Git history and makes deployment across local/staging/prod environments safe.

---

## Step 3: Anti-Proxy QR & Geofencing

In this step we added two layers of **physical presence verification** inside `backend/` before a student is even allowed to run face and voice checks:

1. **15-second rotating HMAC-signed QR tokens** (`QrTokenService.java`, `GET /api/sessions/{id}/qr-token`)
2. **GPS geofencing via the Haversine formula** (`GeoUtils.java`, `POST /api/attendance/validate-qr`)

### 1. Why a Static QR Fails (WhatsApp Sharing) & How a 15-Second Token Stops It

**The problem with a static QR code:**
A static QR code only encodes a fixed string like `{"sessionId": 10}`. A student sitting in the front row can snap a photo and drop it into the class WhatsApp group. Absent students sitting in their hostel room or café can scan the screenshot five minutes later and mark themselves present.

**How our 15-second rotating token stops it:**
- When a teacher starts a session (`POST /api/sessions/start`), Spring Boot generates a unique, cryptographically random `qrSecretKey` for that session and stores it in MySQL (with a default geofence radius of **30 meters**).
- The teacher's dashboard polls `GET /api/sessions/{id}/qr-token` every few seconds. Each token has the format:
  ```text
  <sessionId>.<timestampEpochMs>.<HMAC-SHA256 signature>
  ```
- When a student scans the QR code and calls `POST /api/attendance/validate-qr`, the backend verifies:
  1. **Signature integrity:** Recomputes HMAC-SHA256 using that session's `qrSecretKey` and compares in constant time (`MessageDigest.isEqual`) so nobody can forge a timestamp or swap the `sessionId`.
  2. **Freshness (≤ 15 seconds):** Rejects any token older than 15 seconds with `401 Unauthorized`. Taking a photo, sending it on WhatsApp, opening it, and scanning it almost always takes longer than 15 seconds.
  3. **Duplicate check:** Rejects with `409 Conflict` if the student already marked attendance for this session.
  4. **Geofence check:** Rejects with `403 Forbidden` if the student is farther than `radiusMeters` from the teacher's coordinates.

---

### 2. The Haversine Distance Formula in Plain English

GPS coordinates `(latitude, longitude)` sit on a **curved sphere** (Earth), not a flat sheet of paper. Using simple flat-map Pythagorean distance gives noticeable errors over larger distances or at different latitudes.

The **Haversine formula** calculates the shortest surface distance (*great-circle distance*) between two GPS points in 5 simple steps:

1. **Convert degrees to radians:** Math functions (`sin`, `cos`, `atan2`) expect radians instead of degrees.
2. **Find the angular differences:** Compute `deltaLat = lat2 - lat1` and `deltaLng = lng2 - lng1`.
3. **Compute the chord factor (`a`):** Combine the half-angle sines of latitude and longitude, weighted by `cos(lat1) * cos(lat2)` to account for longitude lines squeezing closer together near the poles.
4. **Compute the central angle (`c`):** Use `c = 2 * atan2(sqrt(a), sqrt(1 - a))` — this is the angle between the two points as seen from the center of the Earth.
5. **Multiply by Earth's radius:** `distance = 6,371,000 * c` (in meters).

In our system, if `distance > session.radiusMeters` (default **30 m**), the student is rejected immediately before reaching the AI service.

---

### 3. Why We Issue a 2-Minute `verificationToken`

After the student passes QR + GPS + duplicate checks, `POST /api/attendance/validate-qr` returns a temporary `verificationToken` valid for **2 minutes (120 seconds)**.

Why not use the 15-second QR token for the face + voice upload, too?
- **Realistic user experience:** Recording a selfie and speaking a short passphrase takes 15–45 seconds. If the biometric endpoint re-checked the 15-second QR token, legitimate students would constantly hit expiration errors.
- **No replay or shortcutting:** The biometric endpoint can require a valid, signed `verificationToken` that proves *"this exact student already passed the live QR + GPS gate for this exact session."*
- **Least-privilege design:** Our `verificationToken` contains `type: "VERIFICATION"`, `studentId`, `sessionId`, and `distanceMeters`, but deliberately omits any `role` claim—so it cannot be abused as a full login JWT to access other API endpoints.

---

### 4. Viva / Interview Q&A (Step 3)

1. **Q: Why sign the QR token with a per-session `qrSecretKey` instead of one global secret?**
   - **A:** Each session is isolated. When a session ends or rotates, a leaked secret from one class cannot be used to forge QR tokens for another teacher's class.

2. **Q: Why use constant-time comparison (`MessageDigest.isEqual`) when checking HMAC signatures?**
   - **A:** Standard string comparison (`equals`) stops at the first mismatching character, which can theoretically leak timing information (timing attack). Constant-time comparison always checks the full signature length.

3. **Q: Can't a student just edit the timestamp inside the QR token to make an old screenshot look fresh?**
   - **A:** No. The timestamp is part of the HMAC-SHA256 input (`sessionId.timestampMs`). Changing even one digit produces a completely different signature, and without `qrSecretKey` the backend immediately rejects it.

4. **Q: Why default `radiusMeters` to 30 meters instead of 5 meters?**
   - **A:** Indoor smartphone GPS typically has 5–20 meters of natural accuracy drift (especially inside concrete classrooms). A 30-meter radius keeps false rejections low for real students while still blocking remote proxies.

5. **Q: Why check QR, duplicate attendance, and GPS before calling the Python AI service?**
   - **A:** Those checks take less than a millisecond and use zero ML compute. Rejecting expired, duplicate, or out-of-range requests early protects the FastAPI service from unnecessary CPU/GPU load.

---

## Step 4: Python FastAPI Microservice Bridge

In this step we stood up the Python AI microservice (`ai-service/`) using **FastAPI** and wired up our first **Java-to-Python HTTP bridge** from Spring Boot (`backend/`) using Spring's modern **`RestClient`**.

### 1. What FastAPI Is & Why It Fits AI Services

**FastAPI** is a modern, high-performance Python web framework built for creating REST APIs with minimal boilerplate.

- **Python-first ML ecosystem:** Libraries like `numpy`, OpenCV, PyTorch, InsightFace/FaceNet, and SpeechBrain all live in Python. FastAPI lets us wrap those models directly as HTTP endpoints.
- **Fast & async-ready:** Built on Starlette and Pydantic, FastAPI handles concurrent HTTP requests cleanly while supporting `async/await` for I/O-bound work (reading uploaded images/audio clips).
- **Automatic validation & OpenAPI docs:** FastAPI automatically validates incoming request types and generates interactive Swagger documentation at `http://localhost:8000/docs`.
- **Lightweight microservice:** Our `ai-service` stays focused and stateless—Spring Boot calls it only when a student has already passed auth, dynamic QR, and GPS geofence checks.

---

### 2. How Java Spring Boot Calls Python (JSON & Multipart Files)

Spring Boot 3 introduced **`RestClient`**—a clean, fluent, synchronous HTTP client that replaces the older `RestTemplate`.

For our health bridge (`AiServiceClient.java`):
```java
Map<String, Object> body = restClient.get()
        .uri("/health")
        .retrieve()
        .body(new ParameterizedTypeReference<>() {});
```

When a client calls `GET http://localhost:8080/api/health/ai`:
1. Spring Boot's `HealthController` delegates to `AiServiceClient.checkHealth()`.
2. `RestClient` sends `GET http://localhost:8000/health` to the Python FastAPI server.
3. FastAPI returns JSON (`{"status": "UP", "service": "ai-service", ...}`).
4. Spring Boot wraps it and returns `200 OK`—or `503 Service Unavailable` if Python is down.

**How multipart files (face selfie & voice audio) will be sent in the next step:**
Java uses `MultiValueMap<String, Object>` with `ByteArrayResource` / `MultipartFile.getResource()` and `MediaType.MULTIPART_FORM_DATA`:
```java
MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
form.add("image", selfieFile.getResource());
form.add("audio", voiceFile.getResource());

restClient.post()
        .uri("/verify")
        .contentType(MediaType.MULTIPART_FORM_DATA)
        .body(form)
        .retrieve()
        .body(VerifyResponse.class);
```
On the Python side, `python-multipart` enables FastAPI to parse those uploaded bytes using `UploadFile = File(...)`.

---

### 3. Key Python Concepts in `main.py` (Explained for a Java Developer)

| Python Concept | Example in `main.py` | Java Equivalent | What It Means |
| --- | --- | --- | --- |
| **Decorator** | `@app.get("/health")` | `@GetMapping("/health")` | Attaches metadata/routing behavior to the function right below it. |
| **Type Hint** | `def health_check() -> Dict[str, str]:` | `public Map<String, String> healthCheck()` | Declares expected input/output types for readability, IDE help, and FastAPI validation. |
| **`async def`** | `async def health_check():` | Non-blocking `CompletableFuture` / reactive handler | Marks the function as a coroutine so the event loop can serve other requests while waiting on I/O. |
| **Virtual Environment (`.venv`)** | `ai-service/.venv` | Project-local Maven dependencies (`pom.xml` + `.m2`) | An isolated folder containing this service's own Python interpreter and installed packages so projects never conflict globally. |

---

## Step 5: Face Recognition with Embeddings

In this step we added production-style face enrollment and verification endpoints to `ai-service/` using **InsightFace (`buffalo_sc` — ArcFace)** running on **ONNX Runtime** (CPU):

- **`POST /face/enroll`** — accepts an uploaded image, detects exactly one face, and returns its 512-number embedding vector (`{"embedding": [...]}`).
- **`POST /face/verify`** — accepts a live image + stored embedding JSON, computes **Cosine Similarity**, and returns `{"match": true/false, "score": float, "threshold": float}`.
- Clean `400 Bad Request` handling for **invalid images**, **0 faces detected**, and **multiple faces detected**.

### 1. Why We Do NOT Compare Raw Pixels or Train a CNN from Scratch

**Why raw pixel comparison fails:**
If you subtract pixel values between two photos of the exact same student, even a tiny change—warmer classroom lighting, moving two inches closer, a slight smile, or a different phone camera—changes *almost every single pixel value*. A raw pixel matcher would falsely reject real students constantly.

**Why we do NOT train a CNN from scratch:**
Training a reliable face-recognition model requires millions of labeled face images, expensive multi-GPU clusters, and weeks of tuning. Instead, we use **transfer learning / pre-trained models**: InsightFace's ArcFace model (`w600k_mbf.onnx`) has already learned rich facial geometry (eye spacing, jawline, nose bridge, cheek structure) from massive datasets. We only run fast *inference* on CPU.

---

### 2. What Is a Face Embedding Vector? (Simple Analogy)

A **face embedding** is a fixed-length list of numbers (in our model, **512 floating-point numbers**) that mathematically summarizes a person's unique facial features—independent of lighting, background, or slight pose changes.

**Analogy — Describing a Song Without Storing the MP3:**
Instead of keeping a 5 MB recording of someone's photo, imagine describing their face using **512 precise measurements** on a slider board (ratio of eye distance to nose length, forehead curvature, chin angle, brow shape, etc.). Two photos of the same person produce sliders in nearly the exact same positions; photos of two different people produce very different slider positions.

Because we store this 512-number JSON array in MySQL (`users.face_embedding`) instead of raw images, verification is **private, tiny (~5–8 KB), and lightning fast**.

---

### 3. How Cosine Similarity Works (Formula + Numeric Example)

Rather than measuring straight-line distance between two vectors, **Cosine Similarity** measures the **angle** between them:

```text
cosine_similarity(A, B) = (A . B) / (||A|| * ||B||)
```

Where:
- `A . B` is the dot product (multiply matching elements and add them up).
- `||A||` and `||B||` are the lengths (L2 norms) of vectors `A` and `B`.
- The result ranges from **`-1.0`** (opposite) to **`0.0`** (unrelated) to **`+1.0`** (identical direction).

**Simple 3-number example:**
- `A = [1, 2, 3]` (enrolled face)
- `B = [2, 4, 6]` (same face, brighter lighting — scaled up by 2x)
  - `A . B = (1*2) + (2*4) + (3*6) = 2 + 8 + 18 = 28`
  - `||A|| = sqrt(1 + 4 + 9) = 3.742`
  - `||B|| = sqrt(4 + 16 + 36) = 7.483`
  - `similarity = 28 / (3.742 * 7.483) = 1.000` (perfect match despite brightness!)
- `C = [3, 0, -1]` (different person)
  - `A . C = 3 + 0 - 3 = 0` -> `similarity = 0.000` (no match)

---

### 4. Threshold Tuning: False Accepts vs. False Rejects

Our service compares `score >= FACE_MATCH_THRESHOLD` (default **`0.45`**):

- **Lowering the threshold** (e.g., `0.25`): Easier for real students to pass in dim light (**fewer False Rejects / FRR**), but increases the risk of letting the wrong person slip through (**more False Accepts / FAR**).
- **Raising the threshold** (e.g., `0.70`): Very strict security (**fewer False Accepts / FAR**), but real students wearing glasses or sitting in side lighting may fail (**more False Rejects / FRR**).

**Actual Test Results on Our Service (`buffalo_sc`, threshold = `0.45`):**

| Test Case | HTTP Status | Result |
| --- | --- | --- |
| Enroll Person A | `200 OK` | `512`-dim embedding extracted |
| Verify Same Person (different lighting/selfie) | `200 OK` | `match: true`, `score: 0.934` |
| Verify Different Person | `200 OK` | `match: false`, `score: 0.1681` |
| Blank Image (0 faces) | `400 Bad Request` | `"No face detected in the image..."` |
| Group Photo (2 faces) | `400 Bad Request` | `"Multiple faces detected (2)..."` |

The huge margin between **0.934** (same person) and **0.1681** (different person) confirms `0.45` cleanly separates genuine matches from impostors.

---

### 5. Viva / Interview Q&A (Step 5)

1. **Q: Why use InsightFace (`buffalo_sc` / ArcFace) with ONNX Runtime?**
   - **A:** ArcFace produces highly discriminative 512-dimensional embeddings, and ONNX Runtime runs the pre-trained model cleanly and fast on standard CPUs (including Apple Silicon `arm64`) without needing a GPU or heavy TensorFlow installs.

2. **Q: Why reject images with multiple faces during enrollment and verification?**
   - **A:** If two faces are in the frame, the system can't guarantee which person belongs to the logged-in student account. Enforcing `len(faces) == 1` prevents enrolling the wrong face or having a friend stand behind the camera.

3. **Q: Why is Cosine Similarity preferred over raw pixel difference?**
   - **A:** Cosine Similarity compares the *direction* of semantic facial embeddings rather than raw brightness/color pixels, making it naturally robust against lighting, resolution, and slight camera-angle changes.

4. **Q: What happens if a hacker steals the `users.face_embedding` column from MySQL?**
   - **A:** They only see 512 floating-point numbers, not a student's actual photo. It is a one-way feature representation that protects biometric privacy while keeping storage tiny.

5. **Q: Why load the InsightFace model with `@lru_cache(maxsize=1)`?**
   - **A:** Loading ONNX weights from disk takes a moment and uses RAM. Caching the initialized `FaceAnalysis` instance means the model loads **once** on the first request and stays warm in memory for all subsequent requests, while keeping `/health` instant.

---

## Step 6: Voice Recognition (Speaker Verification)

In this step we added speaker verification endpoints to `ai-service/` using **Resemblyzer** (`VoiceEncoder`) and **`ffmpeg`** for audio normalization:

- **`POST /voice/enroll`** — accepts a `.wav` or `.webm` (or `.ogg`/`.m4a`) audio clip, converts it to 16 kHz mono PCM `.wav` if needed, extracts a **256-number voice embedding vector**, and returns `{"embedding": [...]}`.
- **`POST /voice/verify`** — accepts a live audio clip + stored embedding JSON, computes **Cosine Similarity**, and returns `{"match": true/false, "score": float, "threshold": float}` (default threshold **`0.75`**).

### 1. How a Voice Clip Becomes a Numerical Vector (Voiceprint)

Just like face recognition turns a photo into a 512-number facial summary, speaker verification turns a spoken audio clip into a **256-number "voiceprint"**:

1. **Normalize the audio:** Resample the clip to **16,000 Hz, mono (1 channel)** PCM `.wav` so every recording uses the exact same audio format.
2. **Preprocess & remove silence:** Resemblyzer's `preprocess_wav()` trims silent pauses (using Voice Activity Detection / `webrtcvad`) and normalizes volume so quiet vs. loud recordings are comparable.
3. **Convert sound to a spectrogram:** The waveform is sliced into tiny overlapping time windows and transformed into **mel-spectrogram** features (which highlight frequency energy similar to how the human ear hears pitch, timbre, and vocal resonance).
4. **Neural network encoding (d-vector):** Resemblyzer's pre-trained PyTorch LSTM (`VoiceEncoder`) reads those acoustic features and compresses the speaker's vocal identity into a fixed **256-dimensional L2-normalized vector**.
5. **Cosine Similarity comparison:** Comparing the live 256-number vector against the stored `users.voice_embedding` produces a similarity score where higher means a stronger speaker match.

---

### 2. Speech-to-Text vs. Speaker Verification

| Feature | Speech-to-Text (ASR) | Speaker Verification (What We Built) |
| --- | --- | --- |
| **Question It Answers** | *What words were said?* | *Who is speaking?* |
| **Output** | Text transcript (e.g., `"Present sir"`) | Numeric similarity score (`0.9592` -> `match: true`) |
| **Example Use Case** | Voice typing, subtitles, chatbots | Biometric login, anti-proxy attendance check |
| **Can Two People Trigger the Same Output?** | Yes — anyone can read the same sentence | No — different vocal cords/timbre produce different voiceprints |

Because we use **Speaker Verification**, a student doesn't even have to say the exact same words during check-in that they said during enrollment—the model checks *their voice identity*, not the transcript.

---

### 3. Why `.webm` → `.wav` Conversion Matters for Browser Recordings

When a React frontend records audio in Chrome/Firefox/Edge using the browser's `MediaRecorder` API, it almost never produces a raw `.wav` file by default—it usually sends compressed **`.webm` (Opus codec)** or `.ogg` audio.

ML audio libraries (`soundfile`, `resemblyzer`, `scipy.io.wavfile`) expect **uncompressed, 16 kHz, mono PCM `.wav`**. Passing a raw browser `.webm` straight into the model will fail to decode.

By routing uploads through **`ffmpeg`** inside `voice_service.py`:
```bash
ffmpeg -y -loglevel error -i input.webm -ac 1 -ar 16000 -f wav normalized.wav
```
we cleanly decode **any** browser format (`.webm`, `.ogg`, `.m4a`, stereo 48 kHz `.wav`) into the exact 16 kHz mono `.wav` format Resemblyzer expects—using a temporary directory that auto-deletes after each request.

---

### 4. Actual Test Results (`resemblyzer`, threshold = `0.75`)

| Test Case | Input Format | HTTP Status | Result |
| --- | --- | --- | --- |
| Enroll Speaker A (Daniel) | `.wav` (16 kHz mono) | `200 OK` | `256`-dim voice embedding extracted |
| Verify Same Speaker (different sentence) | `.webm` (Opus -> `.wav` via `ffmpeg`) | `200 OK` | `match: true`, `score: 0.9592` |
| Verify Different Speaker (Samantha) | `.wav` (16 kHz mono) | `200 OK` | `match: false`, `score: 0.538` |
| Empty Audio File | `.wav` (0 bytes) | `400 Bad Request` | `"Uploaded audio file is empty."` |

The model loaded on CPU in **0.01 seconds**, converted the compressed `.webm` clip seamlessly via `ffmpeg`, and cleanly separated the same speaker (**0.9592**) from a different speaker (**0.538**).

---

## Step 7: Complete Verification Pipeline

In this step we connected **Spring Boot (`backend/`)** directly to **FastAPI (`ai-service/`)** using multipart HTTP uploads via `RestClient`, completing the end-to-end biometric enrollment and attendance pipeline:

- **`POST /api/enroll/face`** (`STUDENT` only) — forwards an uploaded image to FastAPI `POST /face/enroll` and stores the returned 512-number JSON array in `users.face_embedding`.
- **`POST /api/enroll/voice`** (`STUDENT` only) — forwards an uploaded `.wav`/`.webm` clip to FastAPI `POST /voice/enroll` and stores the returned 256-number JSON array in `users.voice_embedding`.
- **`POST /api/attendance/mark`** (`STUDENT` only, `multipart/form-data`) — accepts `verificationToken`, `faceImage`, and `voiceAudio`, validates every security and biometric gate, and inserts a `PRESENT` row into `attendance` **only if ALL checks pass**.

### Step-by-Step Sequence Walkthrough (Every Gate Before Inserting Into `Attendance`)

```text
Student          React Frontend        Spring Boot (8080)        FastAPI (8000)         MySQL DB
   |                   |                       |                       |                   |
   |-- Login --------->|-- POST /auth/login -->|                       |-- verify BCrypt ->|
   |<-- JWT (role) ----|<-- Bearer JWT --------|                       |                   |
   |                   |                       |                       |                   |
   |-- Enroll Selfie ->|-- /api/enroll/face -->|--- /face/enroll ----->| (512-dim vec)     |
   |                   |                       |-- save faceEmbedding -------------------->|
   |-- Enroll Voice -->|-- /api/enroll/voice ->|--- /voice/enroll ---->| (256-dim vec)     |
   |                   |                       |-- save voiceEmbedding ------------------->|
   |                   |                       |                       |                   |
   |-- Scan QR + GPS ->|-- /validate-qr ------>|-- check HMAC <= 15s   |                   |
   |                   |                       |-- check duplicate ----------------------->|
   |                   |                       |-- check Haversine <= radiusMeters         |
   |<-- 2m verifyTok --|<-- verificationToken -|                       |                   |
   |                   |                       |                       |                   |
   |-- Selfie + Voice->|-- /attendance/mark -->|-- verify 2m token     |                   |
   |                   |                       |-- check active & dup -------------------->|
   |                   |                       |-- POST /face/verify ->| (cosine >= 0.45)  |
   |                   |                       |-- POST /voice/verify->| (cosine >= 0.75)  |
   |                   |                       |-- BOTH match == true? |                   |
   |                   |                       |-- INSERT PRESENT ------------------------>|
   |<-- PRESENT -------|<-- 201 + scores ------|                       |                   |
```

**Every single check that must pass before a row is inserted into `attendance`:**

1. **Valid Login JWT (`401` on fail):** Request must carry a valid, unexpired HMAC-SHA256 login JWT.
2. **Role Authorization (`403` on fail):** JWT must have `role = STUDENT` (teachers cannot mark attendance; students cannot start sessions or fetch QR tokens).
3. **Fresh Dynamic QR Token (`401` on fail):** During `/api/attendance/validate-qr`, the QR token's HMAC-SHA256 signature must match the session's `qrSecretKey` and be `<= 15 seconds` old.
4. **Geofence Proximity (`403` on fail):** Haversine distance between teacher and student GPS must be `<= session.radiusMeters` (default `30 m`).
5. **Valid 2-Minute `verificationToken` (`401` / `403` on fail):** On `/api/attendance/mark`, the temporary token must be unexpired, have `type = "VERIFICATION"`, and belong to the exact same logged-in `studentId` and `email`.
6. **Session Active & No Duplicate (`400` / `409` on fail):** The class session must still be active and the student must not already have an attendance row for `(session_id, student_id)` (enforced both in code and by MySQL unique constraint).
7. **Biometrics Enrolled (`400` on fail):** Both `users.face_embedding` and `users.voice_embedding` must already exist.
8. **Face Verification (`403` on fail):** FastAPI `/face/verify` must detect exactly 1 face and return `match: true` (`score >= 0.45`).
9. **Voice Verification (`403` on fail):** FastAPI `/voice/verify` must normalize the audio, extract the 256-dim voiceprint, and return `match: true` (`score >= 0.75`).
10. **Atomic Commit:** **Only if steps 1–9 all succeed** does Spring Boot save `Attendance(status=PRESENT, distanceMeters, faceScore, voiceScore, markedAt)` to MySQL. If **either** face or voice fails, **no `PRESENT` row is inserted**.

---

## Step 8: Frontend Integration & Demo Checklist

In this final step we built the mobile-friendly **React + Vite** web application (`frontend/`) connecting Teachers and Students to our Spring Boot (`backend/`) and FastAPI (`ai-service/`) services:

- **Login / Register (`/login`)** — stores the JWT and role metadata, then routes `TEACHER` to `/teacher` and `STUDENT` to `/student/attendance`.
- **Teacher Dashboard (`/teacher`)** — captures teacher GPS, calls `POST /api/sessions/start`, renders a **live rotating QR code** every **10 seconds** (`qrcode`), polls `GET /api/sessions/{id}/attendance` every 5 seconds to display verified students with distance/face/voice scores, and supports **CSV export**.
- **Student Biometric Enrollment (`/student/enroll`)** — captures a webcam selfie and a 4-second voice clip, then submits them to `POST /api/enroll/face` and `POST /api/enroll/voice`.
- **Student Attendance (`/student/attendance`)** — scans the live QR code via `html5-qrcode` (with a manual token fallback for desktop testing), checks GPS via `POST /api/attendance/validate-qr`, displays a 2-minute countdown if accepted, captures live selfie + 4-second voice clip, submits to `POST /api/attendance/mark`, and shows a clear **PASS / FAIL** result card with exact scores.

---

### 1. How the Browser APIs Work

All three hardware APIs require a **secure context** (`http://localhost` or `https://`) and explicit user permission prompts:

1. **`navigator.mediaDevices.getUserMedia(...)`**
   - Requests live camera (`video: { facingMode: 'user' }`) or microphone (`audio: true`) access.
   - Returns a `MediaStream` attached to a `<video>` element (for the selfie preview) or fed into `MediaRecorder`.
   - To snap a photo, our `SelfieCapture` component draws the current `<video>` frame onto an offscreen `<canvas>` and converts it to a JPEG `Blob`/`File` with `canvas.toBlob(...)`.
   - After capture, we explicitly call `track.stop()` so the browser turns off the camera light immediately.

2. **`MediaRecorder`**
   - Takes the microphone `MediaStream` and records encoded audio chunks in memory (`audio/webm;codecs=opus` when supported).
   - After **4 seconds**, our timer calls `recorder.stop()`, stitches the chunks into a `Blob`/`File`, and previews it in an `<audio controls>` element before uploading via `FormData`.
   - Our FastAPI service then uses `ffmpeg` to normalize `.webm` -> 16 kHz mono PCM `.wav` automatically.

3. **`navigator.geolocation.getCurrentPosition(...)`**
   - Requests the device's current GPS coordinates (`latitude`, `longitude`, `accuracy`) with `enableHighAccuracy: true`.
   - Used by Teachers when starting a class session (defines the geofence center) and by Students when validating the scanned QR code.

---

### 2. Step-by-Step Guide to Run All 3 Services & Demo Live

**Prerequisites:** MySQL running on `localhost:3306` with database `ai_attendance` created:
```sql
CREATE DATABASE IF NOT EXISTS ai_attendance;
```

**Terminal 1 — Python FastAPI AI Service (`http://localhost:8000`)**
```bash
./ai-service/.venv/bin/uvicorn main:app --app-dir ai-service --host 0.0.0.0 --port 8000 --reload
```
Verify: open `http://localhost:8000/health` (expect `{"status": "UP", ...}`).

**Terminal 2 — Spring Boot 3 Backend (`http://localhost:8080`)**
```bash
cd backend
export DB_PASSWORD="your_mysql_password"
JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home mvn spring-boot:run
```
Verify bridge: open `http://localhost:8080/api/health/ai` (expect `backend: "UP"`, `aiService.status: "UP"`).

**Terminal 3 — React + Vite Frontend (`http://localhost:5173`)**
```bash
cd frontend
npm run dev
```
Open `http://localhost:5173` (Vite proxies `/api` requests cleanly to `http://localhost:8080`).

**Live Anti-Proxy Demo Checklist:**
1. **Enroll Student A:** Register a `STUDENT` account -> go to **Biometric Enroll** -> capture selfie -> record 4s voice -> click **Enroll Face** and **Enroll Voice** (confirm both show green dimension counts: `512` and `256`).
2. **Start Teacher Session:** In a second browser/incognito window, register a `TEACHER` account -> click **Start Session** (allow location) -> confirm the QR code rotates every 10 seconds.
3. **Test Genuine Check-In (PASS):** On Student A's window, scan the live QR code (or copy/paste the live token) -> allow GPS -> capture Student A's selfie & 4s voice -> submit -> expect **PASS — PRESENT** and see Student A appear in the Teacher Dashboard's live table with `distance`, `faceScore`, and `voiceScore`.
4. **Test Expired QR Screenshot (FAIL):** Copy a QR token, wait **16+ seconds**, paste and validate -> expect `401 Unauthorized` (*"QR token is invalid or expired"*).
5. **Test Proxy Biometrics (FAIL):** Log in as Student A, scan a fresh QR, then have a **different person** take the selfie or speak -> expect **FAIL — Attendance Not Marked** (`403 Forbidden`) and confirm **no row** is added to the Teacher Dashboard.
6. **Export CSV:** On Teacher Dashboard, click **Export CSV** to download the verified session report.

---

### 3. Known Limitations & Future Upgrades

| Limitation | Why It Happens | Planned Future Upgrade |
| --- | --- | --- |
| **Printed photo / screen replay spoofing** | Standard 2D face embeddings compare facial geometry, not whether the face is a live 3D human. | Add **liveness detection** (blink/head-turn challenge, passive anti-spoofing CNN, or depth checks). |
| **Pre-recorded voice replay** | A friend could play a WhatsApp voice note of the student into the mic. | Require speaking a **random server-issued phrase/digits** during check-in and add Speech-to-Text + anti-spoofing check. |
| **Indoor GPS drift (5–20 m)** | Concrete roofs and multi-story buildings weaken GPS signals, so rooms directly above/below can overlap. | Combine geofencing with **Bluetooth Low Energy (BLE) beacons**, **classroom Wi-Fi BSSID/SSID checks**, or **ultra-wideband (UWB)**. |
| **Mocked GPS coordinates** | Tech-savvy users on rooted phones can spoof browser/device GPS. | Add mobile app attestation (Android Play Integrity / iOS App Attest) and server-side anomaly checks. |
| **Local HTTP on mobile phones** | Browsers block camera/mic/GPS on non-`localhost` HTTP origins. | Deploy behind **HTTPS** (e.g., Nginx/Cloudflare Tunnel/TLS certs) when testing from physical phones over Wi-Fi. |

---

## Step 9: Production Hardening & Real-World Upgrades

After completing the core 8-step pipeline, we added real-world classroom, security, and privacy upgrades across `backend/`, `ai-service/`, and `frontend/`.

### 1. New Features Summary

| Feature | Real-World Problem Solved | Key Files / Endpoints |
| --- | --- | --- |
| **Failed-Attempt Audit Log** | Teachers need visibility into *who* attempted proxy check-ins and *why* they were blocked. | `FailedAttendanceAttempt`, `GET /api/sessions/{id}/failed-attempts` (stages: `QR`, `GPS`, `DUPLICATE`, `TOKEN`, `SESSION`, `BIOMETRIC`, `AI_ERROR`, `LIVENESS`, `SPOOF`, `FACE`, `VOICE`, `FACE_AND_VOICE`) |
| **Late-Arrival Grace Period** | Distinguishes on-time arrivals from late arrivals (default `10` min grace window). | `ClassSession.lateAfterMinutes`, `AttendanceStatus.LATE`, amber badge in Teacher Dashboard & CSV |
| **Teacher Manual Override** | Handles real classroom edge cases (dead battery, cracked camera, GPS drift) without editing MySQL. | `POST /api/sessions/{id}/manual-mark` (`manualOverride`, `overrideReason`), included in CSV export |
| **Student History & 75% Warning** | Students can track exact attendance per subject and see consecutive classes needed to reach 75%. | `GET /api/attendance/my-history`, `StudentHistoryPage.jsx` (`/student/history`) |
| **Single-Admin Control Panel** | Institutions need full CRUD/reporting control while preventing anyone else from registering or creating a secondary admin. | `AdminController` (`/api/admin/**`), `app.admin.email` lock in `AuthService`, `AdminService`, and `JwtAuthenticationFilter` |
| **Random 4-Digit Voice Passphrase** | Stops pre-recorded WhatsApp voice note replay attacks. | `QrTokenService.generatePassphrase()`, signed inside `verificationToken`, shown only after QR + GPS pass |
| **Auto-Timed Directional Liveness & Anti-Spoof** | Raises the bar against static/gallery photo spoofing and phone screens. | `LivenessCapture` (auto 2-frame capture for random `LEFT`/`RIGHT`), `POST /face/verify-liveness`, OpenCV moire/glare/backlight checks + optional `minifasnet.onnx` hook |
| **Biometric Update Approval Workflow** | Prevents unauthorized face/voice overwrites while letting students update (e.g., new spectacles) safely. | `BiometricUpdateRequest`, `GET /api/enroll/status`, `GET /api/admin/biometric-requests`, `approve`/`reject`, side-by-side **Old vs. New** media compare |
| **Device Binding (1 Phone = 1 Student)** | Stops one student in class from logging out and marking attendance for absent friends on the same phone. | `User.registeredDeviceId`, `getDeviceId()` in `auth.js`, `POST /api/admin/users/{id}/reset-device` |
| **Media Encryption & Retention** | Protects biometric preview photos/voice clips on disk for DPDP/GDPR-style privacy hygiene. | `BiometricMediaStorage` (AES-256-GCM encryption at rest, `ENC1` header) + `@Scheduled` 30-day cleanup of expired `req_*` files |

---

### 2. Key Technical Details

- **Single Designated Admin Gmail (`application.properties`):**
  ```properties
  app.admin.email=${ADMIN_EMAIL:admin@gmail.com}
  ```
  Enforced in four places: `AuthService.register`, `AuthService.login`, `JwtAuthenticationFilter`, and `AdminService` (blocks creating, promoting, changing email of, or deleting the sole admin).

- **Biometric Update Preview Encryption (`BiometricMediaStorage.java`):**
  - Every stored photo/audio preview inside `backend/uploads/biometrics/` is encrypted with **AES-256-GCM** using a random 12-byte IV per file.
  - On **Reject**, the temporary pending file is deleted immediately. On **Approve**, the requested file replaces the student's current file.
  - Set `MEDIA_ENCRYPTION_KEY` in production (defaults to SHA-256 of `app.jwt.secret` for local development) and `MEDIA_RETENTION_DAYS` (default `30`).

- **Math for `< 75%` Shortage Warning:**
  To reach 75% attendance from `attended / total`, solve `(attended + x) / (total + x) >= 0.75`:
  ```text
  x >= 3 * total - 4 * attended
  ```

- **Bug Fixes & Testing Quality-of-Life:**
  - Added `useEffect([cameraOn])` in `BiometricCapture.jsx` so the `<video>` stream attaches reliably after mount (fixes black webcam screen).
  - Cleared previous selfie/voice blobs automatically whenever a student validates a new QR token (`clearCapturedBiometrics()` in `StudentAttendancePage.jsx`).
  - Added `"/error"` to `.permitAll()` in `SecurityConfig.java` so `404` responses are never masked as confusing `401` errors.
  - Added `@Autowired` on the primary constructor in `QrTokenService.java` so Spring Boot starts cleanly alongside the unit-test clock constructor.
  - Note: QR rotation is currently set to `30s` refresh / `35s` expiry for convenient local testing; restore `10` (`TeacherDashboard.jsx`) and `15L` (`QrTokenService.java`) for strict production demos.
