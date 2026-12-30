# Backend Service (`backend/`)

**Tech Stack:** Java 17 · Spring Boot 3.4.5 · Spring Security · Spring Data JPA · MySQL (`mysql-connector-j`) · JWT (`jjwt`) · Spring `RestClient`

## Endpoints

| Method | Path | Access | Purpose |
| --- | --- | --- | --- |
| `POST` | `/api/auth/register` | Public | Register a user with BCrypt password hashing & return JWT |
| `POST` | `/api/auth/login` | Public | Authenticate credentials & return JWT with role claim |
| `GET` | `/api/health/ai` | Public | Check Java-to-Python FastAPI connectivity (`http://localhost:8000/health`) |
| `POST` | `/api/sessions/start` | `TEACHER` only | Start a class session (`radiusMeters` defaults to `30.0`, generates `qrSecretKey`) |
| `POST` | `/api/sessions/{sessionId}/end` | `TEACHER` only | End an active class session |
| `GET` | `/api/sessions/{sessionId}/qr-token` | `TEACHER` only | Return a 15-second HMAC-SHA256 signed rotating QR token |
| `GET` | `/api/sessions/active` | Authenticated | List active class sessions |
| `POST` | `/api/enroll/face` | `STUDENT` only | Forward image to FastAPI `/face/enroll` and save `faceEmbedding` in MySQL |
| `POST` | `/api/enroll/voice` | `STUDENT` only | Forward audio to FastAPI `/voice/enroll` and save `voiceEmbedding` in MySQL |
| `POST` | `/api/attendance/validate-qr` | `STUDENT` only | Validate 15s QR, duplicate check, and Haversine geofence; return 2-min `verificationToken` |
| `POST` | `/api/attendance/mark` | `STUDENT` only | Multipart (`verificationToken`, `faceImage`, `voiceAudio`); marks `PRESENT` only if both face and voice pass |

## Configuration & Running Locally

Ensure MySQL (`localhost:3306`, database `ai_attendance`) and FastAPI (`localhost:8000`) are running:

```bash
export DB_PASSWORD="your_mysql_password"
export JWT_SECRET="your_base64_256bit_secret"   # optional for local dev
export AI_SERVICE_URL="http://localhost:8000"    # optional default
mvn spring-boot:run
```

## Running Tests

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home mvn test
```
