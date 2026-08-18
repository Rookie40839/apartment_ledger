# AI Handover Document: ApartmentLedger

**Welcome to the ApartmentLedger project!** This document is designed to get any AI coding assistant or developer fully up to speed on the current state of the codebase, the architectural decisions, and the roadmap forward.

## 🏢 Project Overview
ApartmentLedger is an "Accounting-First Society Management System" designed for multi-tenant housing societies. It handles user authentication, multi-tiered roles (Super Admin, Admin, Resident, Auditor, etc.), GPS-verified resident registrations, and soon, robust double-entry accounting for society financials.

### Tech Stack
- **Backend:** Java 21, Spring Boot 3, Spring Data JPA, Spring Security (JWT), Lombok.
- **Frontend:** React 18, TypeScript, Vite, Tailwind CSS v4.
- **Database & Cache:** PostgreSQL 16 (via Flyway migrations), Redis 7.
- **Infrastructure:** Docker Compose.

---

## 🏗️ What Has Been Built So Far (Phase 1 Completed)

The **Phase 1: Infrastructure & Auth Foundation** is completely finished. 

### 1. Database Schema & Flyway
The entire database schema has been designed and implemented using Flyway (`backend/src/main/resources/db/migration`). It contains 14+ tables:
- `V1` to `V4`: Core tables (`societies`, `admins`, `flats`, `residents`).
- `V5` & `V6`: Auth tables (`invite_tokens`, `refresh_tokens`).
- `V7`: Financials (`billing_config`, `bills`, `payments`, `ledger_entries`, `journal_entries`, `expenses`).
- `V8`: Operations (`complaints`, `documents`, `notices`, `meetings`, `audit_log`, `sheets_config`).

*Note:* `ledger_entries` and `audit_log` use PostgreSQL triggers (`BEFORE UPDATE OR DELETE`) to ensure absolute immutability.

### 2. Spring Boot Backend
- **Security:** Fully implemented JWT-based authentication (`SecurityConfig`, `JwtAuthFilter`, `JwtService`).
- **Isolation:** Multi-tenancy is handled via `society_id` which is injected into the SecurityContext upon login.
- **Services:**
  - `AuthService`: Login, token refresh, password changes.
  - `OtpService`: Redis-backed OTP generation and verification.
  - `GpsService`: Uses the Haversine formula to verify if a resident is physically within a configurable radius (e.g., 500m) of the society coordinates during registration.
  - `AptCodeService`: Generates atomic sequential apartment codes using JPA pessimistic write locks.
  - `RegistrationService`: Handles Society (Admin), Admin Invite, and Resident Invite registration flows.
- **Controllers:** `AuthController`, `RegistrationController`.

### 3. React Frontend
- **Setup:** Vite + React + TypeScript + Tailwind CSS v4.
- **Design System:** Configured in `src/index.css` with a custom color palette (Deep Indigo primary, Emerald accents, Warm Neutrals).
- **Core Components (`src/components/ui`):** Reusable `Button`, `Input`, `PasswordInput`, `Card`, `Modal`, `Badge`, `Spinner`, `OTPInput`, and a browser-native `GPSCapture` component.
- **API Client:** Axios instance in `src/services/api.ts` with automatic JWT bearer injection and 401 token refresh handling.
- **Routing & State:** `AuthContext.tsx` handles global auth state. `App.tsx` has React Router with `<ProtectedRoute>`.
- **Layouts:** `AuthLayout`, `AdminLayout`, `ResidentLayout`.
- **Auth Pages:** Login (Email/Password & OTP UI), Society Registration (2-step with GPS), Admin Registration, Resident Registration (with GPS verification).

---

## 🚀 How to Run the App Locally

1. **Start the Infrastructure:**
   Ensure Docker is running, then start the database and Redis instances:
   ```bash
   docker compose up -d
   ```

2. **Run the Backend:**
   Ensure you have JDK 21 installed.
   ```bash
   cd backend
   ./mvnw spring-boot:run
   ```
   *Note:* The backend runs on `localhost:8080` and will automatically execute Flyway migrations on startup.

3. **Run the Frontend:**
   Ensure you have Node.js installed.
   ```bash
   cd frontend
   npm install
   npm run dev
   ```
   *Note:* The frontend runs on `localhost:5173` and Vite is configured to proxy `/api` requests to `localhost:8080`.

---

## ⏭️ Next Steps: Phase 2 (Core Financials)

The AI continuing this project should move on to implementing **Phase 2: Core Financials**. This phase focuses on the accounting engine of the platform.

### Objectives for Phase 2:
1. **Billing & Invoice Generation:** 
   - CRON jobs to generate monthly maintenance bills based on flat size/type.
   - APIs to view, download, and pay bills.
2. **Payments & Razorpay Integration:**
   - Integrate Razorpay for online payments.
   - Handle webhook callbacks for successful payments.
3. **Double-Entry Ledger:**
   - Write services to automatically insert matching Credit/Debit `journal_entries` when a payment is successful.
   - API endpoints for Auditors and Accountants to view balance sheets and trial balances.
4. **Expense Tracking:**
   - Allow admins to record society expenses (vendor payments, repairs).
5. **Frontend Dashboards:**
   - Build out the actual `AdminDashboard` and `ResidentDashboard` views with charts and recent transactions.

*Good luck vibe coding! The foundation is rock solid.*
