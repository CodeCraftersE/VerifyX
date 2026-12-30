# Frontend Web App (`frontend/`)

**Tech Stack:** React 18 · Vite 6 · React Router · `html5-qrcode` · `qrcode`

## Pages

| Route | Role | Purpose |
| --- | --- | --- |
| `/login` | Public | Login & Register (stores JWT in `localStorage`, routes by role) |
| `/teacher` | `TEACHER` | Start session (GPS), live 10s rotating QR code, live attendance table, CSV export |
| `/student/enroll` | `STUDENT` | Capture webcam selfie + 4s voice clip (`MediaRecorder`) and enroll embeddings |
| `/student/attendance` | `STUDENT` | Scan QR (`html5-qrcode`) + GPS check → 2-min selfie/voice check → Pass/Fail feedback |

## Local Setup & Running

```bash
cd frontend
npm install
npm run dev
```

Vite runs at `http://localhost:5173` and proxies `/api` requests to Spring Boot at `http://localhost:8080`.

## Production Build

```bash
npm run build
```
