# Smart Krishi Sahayak: Setup & Installation Guide

## 1. System Requirements & Prerequisites

Before setting up the project locally, verify that the following tools are installed on your machine:

| Tool | Recommended Version | Verification Command |
|---|---|---|
| **JDK (Java Development Kit)** | Java 17 LTS or 21 LTS | `java -version` |
| **Build Tool** | Apache Maven 3.8+ | `mvn -version` |
| **Database** | Supabase PostgreSQL 15+ | Supabase SQL Editor / `psql` |
| **Version Control** | Git 2.x+ | `git --version` |
| **Code Editor** | VS Code / IntelliJ IDEA / Eclipse | - |

---

## 2. Environment Configuration (`.env.example`)

Create a `.env` file in the root of `CEP_PROJECT/` (or set Environment Variables in your system). **Never commit the `.env` file to Git.**

```env
# Supabase PostgreSQL Database Configuration
# Option A: Transaction Pooler URL (port 6543, recommended for IPv4 / Vercel)
SPRING_DATASOURCE_URL=jdbc:postgresql://aws-0-ap-south-1.pooler.supabase.com:6543/postgres?sslmode=require&prepareThreshold=0
DB_USERNAME=postgres.your_supabase_project_ref
DB_PASSWORD=your_supabase_db_password
JPA_DDL_AUTO=validate

# Spring Security JWT Configuration
# Set a 256-bit secret key for HMAC-SHA256 signing
JWT_SECRET=404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970
JWT_EXPIRATION_MS=86400000

# Initial Admin Seeding Configuration
ADMIN_MOBILE=9999999999
ADMIN_EMAIL=admin@smartkrishi.gov.in
ADMIN_PASSWORD=Admin@123

# Server Port
PORT=8080
```

---

## 3. Initial Admin Account Seeding
Upon application startup, if no user with `ROLE_ADMIN` exists in the database, `AdminInitializer` automatically seeds the initial administrator account using `ADMIN_MOBILE` and `ADMIN_PASSWORD`.

- **Default Admin Credentials (Dev):**
  - **Mobile Number:** `9999999999`
  - **Password:** `Admin@123`

---

## 4. Testing Authentication APIs locally

### 4.1 Farmer Registration
```bash
curl -X POST http://localhost:8080/api/v1/auth/register \
  -H "Content-Type: application/json" \
  -d '{
    "fullName": "Ramesh Patil",
    "mobileNumber": "9876543210",
    "password": "FarmerPassword123",
    "preferredLanguage": "MR",
    "district": "Nashik"
  }'
```

### 4.2 Login to receive JWT
```bash
curl -X POST http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{
    "mobileNumberOrEmail": "9876543210",
    "password": "FarmerPassword123"
  }'
```
### 4.3 Access Protected `/me` Profile Endpoint
```bash
curl -X GET http://localhost:8080/api/v1/auth/me \
  -H "Authorization: Bearer YOUR_JWT_TOKEN_HERE"
```
---

## 3. Database Initialization (Supabase PostgreSQL)

1. Open your **Supabase Dashboard -> SQL Editor**.
2. Execute the safe, idempotent migration script [`supabase/migrations/20261201_001_schema_sync_and_rls.sql`](../supabase/migrations/20261201_001_schema_sync_and_rls.sql) to align all 9 core tables, create `disease_detections`, synchronize sequences, and configure Row Level Security (RLS).
3. Run [`supabase/migrations/20261201_002_verify_schema_and_policies.sql`](../supabase/migrations/20261201_002_verify_schema_and_policies.sql) to confirm column types and RLS policies.
4. Set `SPRING_DATASOURCE_URL` (with `sslmode=require&prepareThreshold=0`), `DB_USERNAME`, `DB_PASSWORD`, and `JPA_DDL_AUTO=validate` in `.env` (never commit `.env`).

*(Note: Never set `JPA_DDL_AUTO=create` or `create-drop` against Supabase; `validate` verifies the Hibernate schema safely without deleting data.)*

---

## 4. Building & Running the Application

### 4.1 Clone Repository & Navigate
```bash
git clone https://github.com/your-org/CEP_PROJECT.git
cd CEP_PROJECT
```

### 4.2 Build Spring Boot Application
```bash
mvn clean package -DskipTests
```

### 4.3 Run Spring Boot Backend & Web Server
```bash
mvn spring-boot:run
```
Alternatively, run the packaged JAR file:
```bash
java -jar target/smart-krishi-sahayak-1.0.0.jar
```

---

## 5. Accessing the Web Application & Frontend Architecture

Once the console displays `Started SmartKrishiSahayakApplication in X seconds`, open your web browser:

- **Public Landing Page:** [http://localhost:8080/](http://localhost:8080/) (or `index.html`)
- **Farmer Registration:** [http://localhost:8080/register.html](http://localhost:8080/register.html)
- **Login Page:** [http://localhost:8080/login.html](http://localhost:8080/login.html)
- **Farmer Dashboard:** [http://localhost:8080/farmer-dashboard.html](http://localhost:8080/farmer-dashboard.html) (Requires login)
- **Crop Information Hub:** [http://localhost:8080/crop-info.html](http://localhost:8080/crop-info.html) (Requires login)
- **Admin Dashboard:** [http://localhost:8080/admin-dashboard.html](http://localhost:8080/admin-dashboard.html) (Requires `ROLE_ADMIN`)

### 5.1 Frontend Structure
The frontend is built with vanilla HTML5, CSS3, JavaScript (ES6+), Bootstrap 5, and served directly as static resources by Spring Boot:

```
src/main/resources/static/
├── index.html            # Public Landing Page
├── login.html            # Authentication Login Page
├── register.html         # Farmer Registration Page
├── farmer-dashboard.html # Farmer Profile & Services Dashboard
├── crop-info.html        # Crop Information Hub & Verified Knowledge Viewer
├── admin-dashboard.html  # Administrator Control Center
├── css/
│   ├── style.css         # Global design system & theme
│   ├── auth.css          # Login & registration layouts
│   └── dashboard.css     # Dashboard cards & grid layouts
├── js/
│   ├── api.js            # Centralized fetch client (adds Bearer token, handles 401/403)
│   ├── auth.js           # JWT token management & role redirect logic
│   ├── utils.js          # Toast notifications & button loaders
│   ├── i18n.js           # Client-side dynamic multilingual manager
│   ├── crop.js           # Crop browser, multilingual search, filter, and modal controller
│   ├── login.js          # Login page controller
│   ├── register.js       # Registration form controller
│   ├── farmer-dashboard.js # Farmer dashboard controller (GET /api/v1/auth/me)
│   └── admin-dashboard.js  # Admin dashboard controller
└── lang/
    ├── en.json           # English dictionary
    ├── mr.json           # Marathi (मराठी) dictionary
    └── hi.json           # Hindi (हिंदी) dictionary
```

### 5.2 Automated Data Seeding
Upon application startup:
1. `AdminInitializer` creates the default system administrator account if no admin exists.
2. `CropDataInitializer` seeds 10 realistic Maharashtra crop varieties (Cotton, Soybean, Sugarcane, Onion, Wheat, Turmeric, Pomegranate, Jowar, Gram, Tomato) along with published verified agriculture advisories across Pest Control, Fertilizer, Irrigation, and Sowing categories in English, Marathi, and Hindi if `cropRepository.count() == 0`.

### 5.2 Multilingual Support
The application natively supports **English (EN)**, **Marathi (MR)**, and **Hindi (HI)**. Users can switch languages dynamically from the dropdown selector on any page, and the choice is persisted in local storage.

### 5.3 Authentication & Authorization
- **JWT Storage:** Tokens are stored in browser `localStorage` upon successful authentication and sent automatically via `Authorization: Bearer <token>` headers.
- **Role Redirection:** Upon login, `ROLE_FARMER` users are routed to `farmer-dashboard.html`, while `ROLE_ADMIN` users are routed to `admin-dashboard.html`.
- **Route Guarding:** Unauthenticated requests to protected dashboards automatically redirect to `login.html`. Non-admin users attempting to access the admin dashboard are rejected and redirected.


## 6. Switching AI Modes

The application supports a pluggable AI provider architecture using the `AiChatService` interface. You can easily switch between offline development mode and the live Google Gemini API.

### 6.1 Offline / Mock AI Mode (Default for Development & Tests)
In `.env` or system environment variables:
```env
AI_PROVIDER=mock
```
Or in `application.yml`:
```yaml
app:
  ai:
    provider: mock
```
- Requires **zero external network access** and **no API keys**.
- Returns predictable, trilingual agricultural mock responses (`[MOCK AI]`).
- Automatically active in automated test suites (`@ActiveProfiles("test")`).

### 6.2 Google Gemini Live AI Mode
To use the live Google Gemini API:
1. Obtain an API key from [Google AI Studio](https://aistudio.google.com/).
2. Set the environment variables in your `.env` file:
```env
AI_PROVIDER=gemini
GEMINI_API_KEY=AIzaSyYourActualGeminiApiKeyHere
GEMINI_MODEL=gemini-1.5-flash
```
3. (Optional) Custom settings in `application.yml`:
```yaml
app:
  ai:
    provider: ${AI_PROVIDER:mock}
    gemini:
      api-key: ${GEMINI_API_KEY:}
      model: ${GEMINI_MODEL:gemini-1.5-flash}
      base-url: ${GEMINI_BASE_URL:https://generativelanguage.googleapis.com}
      timeout-ms: ${GEMINI_TIMEOUT_MS:15000}
```
### 6.3 AI Error and Fallback Behavior
- If `AI_PROVIDER=gemini` is set but `GEMINI_API_KEY` is missing or empty, the application throws an `AiServiceException` returning HTTP 503 (`AI Service unavailable: Gemini API key is not configured`) without leaking credentials or stack traces.
- Network timeouts (default 15,000 ms) prevent the application from hanging on slow provider responses.
- API keys and query parameters are stripped/masked from all error logs.

### 6.4 Knowledge-Grounded Advisory (Step 5D)
- Regardless of whether `AI_PROVIDER` is set to `mock` or `gemini`, `AgricultureKnowledgeService` deterministically scans the farmer query for crop names (English, Marathi, Hindi) and agricultural categories (Pest Control, Fertilizer Management, Sowing, Irrigation).
- Factual advisory records from `verified_agriculture_content` with `is_published = true` are injected as structured context into Gemini prompt calls.
- If no verified content is found for a specific crop/topic, Gemini explicitly provides a no-knowledge disclosure and advises contacting a local Krishi Seva Kendra, eliminating ungrounded hallucinations.
### 6.5 Safety & Expert Referral Layer (Step 5E)
- Deterministic safety classification (`AgricultureSafetyService`) assigns each query to a risk tier: `LOW_RISK`, `MEDIUM_RISK`, or `HIGH_RISK`.
- Off-topic queries (coding, sports, politics) receive polite, immediate localized redirects in English, Marathi, or Hindi without incurring LLM costs or latency.
- High-risk queries (chemical mixtures, exact pesticide dosages) automatically append mandatory local Krishi Seva Kendra / Agriculture Officer referral disclaimers to ensure farmer safety.

### 6.6 Farmer Chatbot Web Interface & Chat History UX (Steps 5F & 5G)
- Accessible at `/chatbot.html` or directly from the Farmer Dashboard card.
- **Multilingual Support**: Supports seamless language switching (`EN`, `MR`, `HI`) via the top navigation dropdown.
- **Session Flow & History UX**:
  - Automatically loads previous chat sessions via `GET /api/v1/chat/sessions` with most recent updated first.
  - **Active Session Persistence**: Restores active conversation on page reload using `sessionStorage` with server-side validation.
  - **Deferred Session Creation**: "+ New Chat" resets the interface to a welcome screen; backend session is created only when the first question is sent.
  - **Smart Title Generation**: Automatically names sessions from the farmer's initial inquiry rather than generic timestamps.
  - **Real-Time Client Search**: Real-time filtering by conversation title and language in the sidebar.
  - **Race Condition Prevention**: Prevents out-of-order message rendering during rapid session switching.
- **Interactive Features**:
  - Shimmer skeleton loaders during network fetches and retry buttons on failures.
  - Welcome screen with clickable prompt chips in English, Marathi, and Hindi.
  - Animated typing/thinking indicator while waiting for server response.
  - Distinct message styling with formatted bullet points, line breaks, and highlighted expert referral notice cards.
  - Mobile responsive drawer with toggle button and backdrop overlay.

### 6.7 My Farm / Farmer Profile Module (Phase 6)
- **Endpoint URLs**: `GET /api/v1/farmer/profile`, `PUT /api/v1/farmer/profile`
- **Farmer Interface**: Accessible via `/my-farm.html` and directly from the Farmer Dashboard card.
- **Strict User Ownership**: Profile retrieval and updates are authoritatively bound to the authenticated JWT principal.
- **Features**:
  - Personal details (Full Name, read-only Mobile Number, Email, Preferred Language).
  - Farm location (State, District, Taluka, Village).
  - Land and soil details (Land Size in Acres with range validation, Soil Type).
  - Primary crops selection with visual tag badges.
  - View mode vs interactive Edit mode with live client and server validation.
  - Full multilingual support in English, Marathi (मराठी), and Hindi (हिंदी).

