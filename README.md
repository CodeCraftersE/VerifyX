# AI Attendance System

An end-to-end, multi-factor attendance verification platform combining dynamic QR codes, GPS proximity checks, facial recognition, and voice verification.

## Monorepo Structure

```text
AI attendance system/
├── backend/          # Java 17 + Spring Boot 3 (auth, dynamic QR, GPS proximity, DB)
├── ai-service/       # Python + FastAPI (face recognition + voice verification)
├── frontend/         # React + Vite (mobile-friendly student scanner & teacher dashboard)
├── PROJECT_GUIDE.md  # Master architecture & step-by-step build guide
├── PROJECT_GUIDE.pdf # Compiled PDF version of PROJECT_GUIDE.md
└── update_pdf.py     # Helper script to regenerate PROJECT_GUIDE.pdf
```

## Quick Overview

| Service | Tech Stack | Primary Responsibility |
| --- | --- | --- |
| `backend/` | Java 17, Spring Boot 3 | Authentication, RBAC, dynamic QR generation, GPS proximity validation, database persistence, orchestration |
| `ai-service/` | Python, FastAPI | Face embedding & recognition, voiceprint verification, confidence scoring |
| `frontend/` | React, Vite | Student mobile QR/camera/mic scanner & Teacher live session dashboard |

## Documentation

Read [PROJECT_GUIDE.md](./PROJECT_GUIDE.md) (or the compiled `PROJECT_GUIDE.pdf`) for the full architecture, explanations, and step-by-step guide.

To regenerate `PROJECT_GUIDE.pdf` after editing `PROJECT_GUIDE.md`:

```bash
python3 update_pdf.py
```
