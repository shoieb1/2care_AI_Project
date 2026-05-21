# 🏥 2Care.AI — Voice Health Assistant

Real-time multilingual voice AI agent for clinical appointment booking. Built with **Java, Spring Boot, and Groq LLM** — backed by **MySQL**.

---

## ✨ Features

- **Voice & Text Chat** — Talk or type to book, reschedule, or cancel appointments
- **Multilingual** — English, Hindi, Tamil support with auto-detection
- **Smart Booking Flow** — Step-by-step guided appointment booking with validation
- **Indian Phone Validation** — Only accepts +91 numbers starting with 6/7/8/9
- **Email Notifications** — Sends booking, cancellation & reschedule confirmations
- **10-Min Buffer Rule** — Cannot book appointments less than 10 minutes from now
- **Sliding Cache** — 1-hour temporary cache for repeated queries (reduces API calls)
- **Dashboard** — Live view of doctors, latency, and system config
- **Campaign Manager** — Appointment reminders & follow-up campaigns
- **Reasoning Traces** — Visible tool call traces with execution timing
- **Latency Tracking** — Real-time per-stage pipeline latency measurement

---

## 🚀 Quick Start

### Prerequisites

- **Java 17+** — [Download](https://adoptium.net/)
- **Maven 3.8+** — [Download](https://maven.apache.org/download.cgi)
- **MySQL 8.x** — [Download](https://dev.mysql.com/downloads/mysql/)

### Setup

```bash
# 1. Clone & navigate
git clone https://github.com/yourusername/2care-ai.git
cd 2care-ai/2care-ai-springboot

# 2. Set environment variables
#    Windows:
set OPENAI_API_KEY=gsk-your-groq-api-key
set SMTP_EMAIL=your-email@gmail.com
set SMTP_PASSWORD=your-app-password

#    Linux/Mac:
export OPENAI_API_KEY=gsk-your-groq-api-key
export SMTP_EMAIL=your-email@gmail.com
export SMTP_PASSWORD=your-app-password

# 3. Make sure MySQL is running on localhost:3306
#    The app will auto-create the 'twocare_ai' database

# 4. Build & Run
mvn spring-boot:run
```

Open **http://localhost:8000** in your browser.

---

## ⚙️ Configuration

Configuration is managed via `application.properties` and environment variables:

| Variable | Required | Description |
|---|---|---|
| `OPENAI_API_KEY` | ✅ | Groq API key (starts with `gsk_`) or OpenAI key |
| `DEEPGRAM_API_KEY` | ❌ | Deepgram key for Speech-to-Text |
| `LLM_MODEL` | ❌ | `llama-3.1-8b-instant` (default) or `gpt-4o` |
| `TTS_PROVIDER` | ❌ | `browser` (default/free) / `elevenlabs` / `openai` |
| `SMTP_EMAIL` | ❌ | Gmail address for sending notifications |
| `SMTP_PASSWORD` | ❌ | Gmail App Password ([Generate here](https://myaccount.google.com/apppasswords)) |

### MySQL Database

Default config (auto-creates database):
```properties
spring.datasource.url=jdbc:mysql://localhost:3306/twocare_ai?createDatabaseIfNotExist=true
spring.datasource.username=root
spring.datasource.password=root
```

> **Tip:** To use H2 instead of MySQL (no install required), change in `application.properties`:
> ```properties
> spring.datasource.url=jdbc:h2:file:./data/twocare
> spring.datasource.driver-class-name=org.h2.Driver
> spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect
> ```

---

## 🏗️ Architecture

```mermaid
graph TD
    subgraph Client["🌐 Client Layer — Web Browser"]
        STT["🎙️ Voice Input<br/>(Web Speech API)"]
        WSClient["WebSocket Client"]
        TTS["🔊 Voice Output<br/>(Speech Synthesis)"]
        STT --> WSClient
        WSClient --> TTS
    end

    subgraph Backend["☕ Spring Boot Backend"]
        WSHandler["VoiceWebSocketHandler<br/>+ Latency Tracking"]
        Agent["AgentService<br/>(LLM Orchestrator)"]
        Tools["Tool Router"]
        ApptSvc["AppointmentService"]
        DocSvc["DoctorDataProvider"]
        MemSvc["MemoryService"]
        LangSvc["LanguageService"]
        LatSvc["LatencyMetrics"]
        EmailSvc["EmailService<br/>(@Async)"]
        CampSvc["CampaignService"]

        WSHandler <--> Agent
        Agent --> Tools
        Tools --> ApptSvc
        Tools --> DocSvc
        Tools --> MemSvc
        Tools --> LangSvc
        WSHandler --> LatSvc
    end

    subgraph External["☁️ External Services"]
        LLM["Groq / OpenAI API"]
        SMTP["Gmail SMTP"]
    end

    subgraph Data["🗄️ MySQL Database"]
        Patients["patients"]
        Appointments["appointments"]
        Campaigns["campaigns"]
        PatMem["patient_memory"]
    end

    WSClient -- "WebSocket /ws/voice" --> WSHandler
    Agent -- "HTTP (OkHttp)" --> LLM
    EmailSvc --> SMTP
    ApptSvc --> Appointments
    ApptSvc --> EmailSvc
    MemSvc --> PatMem
    CampSvc --> Campaigns
```

### Pipeline Flow

```
User speaks → Web Speech API (STT) → WebSocket → Agent Service → Groq LLM
                                                      ↓
                                               Tool Execution
                                          (Appointment, Doctor, Memory)
                                                      ↓
                                              LLM Final Response
                                                      ↓
                                            WebSocket → Browser TTS → User hears
```

### Component Responsibilities

| Component | Role |
|---|---|
| **VoiceWebSocketHandler** | Manages WebSocket lifecycle, measures pipeline latency, forwards reasoning traces |
| **AgentService** | LLM orchestrator — builds prompts, executes tool calls, tracks per-call timing |
| **AppointmentService** | CRUD + conflict detection + phone validation + time buffer enforcement |
| **MemoryService** | Dual-level memory: session (ConcurrentHashMap) + persistent (MySQL) |
| **LanguageService** | Script-based language detection (Devanagari/Tamil/Latin regex) |
| **EmailService** | Async email notifications via Gmail SMTP |
| **LatencyMetrics** | Bounded deque storing per-request stage timings with aggregation |
| **CampaignService** | Outbound campaign CRUD with status tracking |

### Project Structure

```
2care-ai-springboot/
├── pom.xml                              # Maven build config
├── .env.example                         # Environment variable template
└── src/main/
    ├── java/com/twocare/
    │   ├── TwoCareApplication.java      # Spring Boot entry point (@EnableAsync)
    │   ├── config/
    │   │   ├── AppConfig.java           # @ConfigurationProperties
    │   │   ├── WebConfig.java           # CORS & static resources
    │   │   ├── WebSocketConfig.java     # WS endpoint registration
    │   │   ├── VoiceWebSocketHandler.java  # Real-time voice handler + latency
    │   │   └── DataSeeder.java          # Seed patients on first run
    │   ├── model/
    │   │   ├── entity/                  # JPA Entities
    │   │   │   ├── PatientEntity.java
    │   │   │   ├── AppointmentEntity.java
    │   │   │   ├── CampaignEntity.java
    │   │   │   └── PatientMemoryEntity.java
    │   │   ├── dto/                     # Data Transfer Objects
    │   │   │   ├── AgentResponse.java       # LLM response + traces + timing
    │   │   │   ├── AppointmentCreateDTO.java
    │   │   │   ├── AppointmentUpdateDTO.java
    │   │   │   ├── CampaignCreateDTO.java
    │   │   │   ├── DoctorDTO.java
    │   │   │   └── SessionMemory.java
    │   │   └── enums/
    │   │       ├── AppointmentStatus.java
    │   │       └── CampaignStatus.java
    │   ├── repository/                  # Spring Data JPA Repositories
    │   │   ├── PatientRepository.java
    │   │   ├── AppointmentRepository.java
    │   │   ├── CampaignRepository.java
    │   │   └── PatientMemoryRepository.java
    │   ├── service/
    │   │   ├── AgentService.java        # LLM agent + tool calling + cache + traces
    │   │   ├── AppointmentService.java  # Booking CRUD + conflict detection
    │   │   ├── CampaignService.java     # Outbound campaign management
    │   │   ├── DoctorDataProvider.java  # Seed doctor data
    │   │   ├── EmailService.java        # Gmail SMTP (async)
    │   │   ├── LanguageService.java     # Script-based language detection
    │   │   ├── LatencyMetrics.java      # Pipeline latency tracking & aggregation
    │   │   └── MemoryService.java       # Session + persistent memory
    │   ├── controller/
    │   │   ├── HealthController.java    # /api/health, /api/latency (real metrics)
    │   │   ├── PatientController.java   # /api/patients
    │   │   ├── AppointmentController.java # /api/appointments
    │   │   ├── DoctorController.java    # /api/doctors
    │   │   ├── CampaignController.java  # /api/campaigns
    │   │   └── ChatController.java      # /api/chat (with traces + latency)
    │   └── util/
    │       └── DateTimeUtils.java       # Date/time parsing helpers
    └── resources/
        ├── application.properties       # Spring Boot config
        └── static/                      # Frontend (unchanged)
            ├── index.html
            ├── styles.css
            └── app.js
```

---

## 📡 API Endpoints

| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/` | Web client UI |
| `GET` | `/api/health` | Health check + system config |
| `GET` | `/api/patients` | List patients (from MySQL) |
| `GET` | `/api/doctors` | List doctors |
| `GET` | `/api/appointments` | List appointments (filter: `?phone=+91...`) |
| `POST` | `/api/appointments` | Create appointment |
| `PUT` | `/api/appointments/{id}` | Update/reschedule appointment |
| `DELETE` | `/api/appointments/{id}` | Cancel appointment |
| `GET` | `/api/availability` | Check doctor availability |
| `GET` | `/api/latency` | Latency metrics (real aggregated data) |
| `POST` | `/api/chat` | Text chat (with traces + latency in response) |
| `GET` | `/api/campaigns` | List campaigns |
| `POST` | `/api/campaigns` | Create campaign |
| `POST` | `/api/campaigns/reminder` | Create reminder campaign |
| `POST` | `/api/campaigns/followup` | Create follow-up campaign |
| `WS` | `/ws/voice` | Real-time voice WebSocket |

---

## 🤖 Booking Flow

The AI follows a strict step-by-step flow:

1. **Department** — Ask speciality (Cardiology, Dermatology, etc.)
2. **Doctor** — Suggest & confirm doctor preference
3. **Date** — Ask preferred date
4. **Time** — Ask preferred time (validates 10-min buffer)
5. **Name** — Ask patient full name
6. **Phone** — Ask mobile number (validates Indian +91 format)
7. **Email** — Ask email for confirmation
8. **Confirm** — Review all details with patient
9. **Book** — Create appointment + send email

---

## 📧 Email Notifications

Emails are sent asynchronously via Gmail SMTP (`@Async` + `@EnableAsync`) for:
- ✅ **Booking confirmation** — with Appointment ID, doctor, date/time, phone
- 🔄 **Reschedule notification** — with updated date/time
- ❌ **Cancellation notification** — with reason

Sender displays as: `2Care Appointments`

---

## ⏱️ Latency Design & Measurement

### Target: < 450ms end-to-end

The pipeline is measured at three stages per request, with all timings recorded in `LatencyMetrics`:

| Stage | What's Measured | How |
|---|---|---|
| **STT** | Time from client `speech_end_ts` to server message receipt | `System.currentTimeMillis() - (speech_end_ts * 1000)` |
| **LLM** | Time for Groq/OpenAI API call(s) — includes tool execution | `System.currentTimeMillis()` around `callLlm()` in AgentService |
| **TTS** | Server-side TTS processing | 0ms for browser TTS (client-side), measured for ElevenLabs/OpenAI |

### Latency Breakdown (Typical)

```
┌─────────────────────────────────────────────────────┐
│  STT (Browser Web Speech API)    ~0ms server-side   │
│  ─────────────────────────────────────              │
│  LLM Call #1 (with tools)        ~150-300ms         │
│  Tool Execution                  ~5-50ms            │
│  LLM Call #2 (final response)    ~100-200ms         │
│  ─────────────────────────────────────              │
│  TTS (Browser Speech Synthesis)  ~0ms server-side   │
│                                                     │
│  Total Server-Side:              ~200-400ms ✓       │
└─────────────────────────────────────────────────────┘
```

### How Latency Is Tracked

1. **Per-request**: `VoiceWebSocketHandler` times the full pipeline and sends real `latency` data in every WebSocket response
2. **Per-tool**: `AgentService` times each LLM call and tool execution, returned in `AgentResponse`
3. **Aggregated**: `LatencyMetrics` service stores the last 200 records in a bounded deque — exposed via `GET /api/latency`
4. **Logged**: Every request logs `📊 Pipeline total: Xms (STT: Xms + LLM: Xms + TTS: Xms) — Target ✓ MET`

### Optimizations Applied

- **Sliding Cache**: 1-hour TTL cache in `AgentService` reduces redundant LLM calls for repeated queries
- **Async Email**: `@Async` + `@EnableAsync` ensures email sending never blocks the response pipeline
- **OkHttp Connection Reuse**: Single `OkHttpClient` instance with connection pooling
- **HikariCP**: Spring Boot default connection pool for MySQL
- **Conversation Windowing**: Max 20 turns in session memory to limit token usage per LLM call
- **Small Model**: `llama-3.1-8b-instant` on Groq for fastest inference (~150ms)

---

## 🧠 Memory Design

### Two-Level Memory Architecture

Memory is the most critical design decision for a voice agent that needs to feel context-aware across conversations.

#### Level 1: Session Memory (In-Process)

| Property | Value |
|---|---|
| **Storage** | `ConcurrentHashMap<String, SessionMemory>` in `MemoryService` |
| **Lifetime** | Created on `start_session`, destroyed on `end_session` or WebSocket close |
| **Contents** | Conversation history (last 20 turns), current intent, extracted entities, active appointment, language |
| **Prompt Integration** | `getSessionContext()` injects patient name, phone, preferred doctor, and current intent into the LLM system prompt |

**Why ConcurrentHashMap?** For a single-server deployment, in-process memory gives the lowest possible latency for context retrieval — no network hop to Redis. The trade-off is that sessions are lost on server restart, which is acceptable for voice calls (they're ephemeral by nature).

#### Level 2: Persistent Memory (MySQL)

| Property | Value |
|---|---|
| **Storage** | `patient_memory` table via JPA (`PatientMemoryRepository`) |
| **Key** | Patient phone number (unique identifier across sessions) |
| **Contents** | Patient name, preferred language, preferred doctor, interaction summaries (JSON array, max 10), last interaction timestamp |
| **Lifecycle** | Written when a session ends (`endSession()` → `saveToPersistent()`), loaded when a session starts for a known patient |

**Why MySQL (not Redis)?** Persistent memory must survive restarts and is queried at session-start (not in the hot path). MySQL provides durability, relational integrity with the `appointments` table, and zero additional infrastructure.

#### Prompt Integration Flow

```
Session Start → Load persistent memory for phone number
     ↓
Each Turn → Add to conversation history (max 20 turns)
     ↓
LLM Call → buildSystemPrompt() injects:
            - Patient name, phone (from persistent)
            - Preferred doctor (from persistent)
            - Current intent (from session)
            - Extracted entities (from session)
     ↓
Session End → Save summary to persistent memory
```

---

## 🔧 Reasoning Traces

Every tool call made by the LLM agent is captured and sent to the frontend:

```json
{
  "tool_traces": [
    {
      "tool": "check_doctor_availability",
      "args": {"speciality": "Cardiology", "date": "2025-01-15"},
      "duration_ms": 12,
      "success": true
    },
    {
      "tool": "book_appointment",
      "args": {"patient_name": "John", "patient_phone": "+919876543210", ...},
      "duration_ms": 45,
      "success": true
    }
  ]
}
```

Traces are visible in:
- **WebSocket responses** (`tool_traces` field in every `text_response` message)
- **REST `/api/chat` responses** (`tool_traces` field)
- **Frontend UI** ("Reasoning Trace" panel in the web client)
- **Server logs** (`🔧 Tool executed: book_appointment — 45ms — OK`)

---

## 🔄 Tradeoffs & Design Decisions

| Decision | Chose | Alternative | Why |
|---|---|---|---|
| **Language** | Java/Spring Boot | Python/FastAPI | Production-grade, type-safe, better for enterprise deployment |
| **LLM Provider** | Groq (LLaMA 3.1 8B) | OpenAI GPT-4o | Groq gives ~150ms inference vs ~800ms for GPT-4o. Free tier = 100K tokens/day |
| **STT** | Browser Web Speech API | Deepgram server-side | Zero latency on server, no API cost. Trade-off: Chrome-only |
| **TTS** | Browser Speech Synthesis | ElevenLabs | Zero latency on server, no API cost. Trade-off: robotic voice quality |
| **Session Memory** | ConcurrentHashMap | Redis | Zero network latency. Trade-off: lost on restart, single-server only |
| **Persistent Memory** | MySQL | Redis with TTL | Durable, relational (joins with appointments). Trade-off: slower than Redis |
| **HTTP Client** | OkHttp | WebClient (reactive) | Simpler for synchronous tool calling. Trade-off: thread-per-request model |
| **Cache** | In-memory sliding cache | Redis | Zero network hop. Trade-off: per-instance only |
| **Email** | @Async on thread pool | Message queue (RabbitMQ) | Simpler. Trade-off: no retry/dead-letter |

---

## ⚠️ Known Limitations

1. **Single-server only** — Session memory lives in ConcurrentHashMap, not shared across instances. Horizontal scaling would require Redis-backed sessions.
2. **Browser STT dependency** — Web Speech API requires Chrome/Edge. Firefox and Safari have limited or no support.
3. **No audio streaming** — Current pipeline sends text over WebSocket (not raw audio). True sub-450ms requires streaming audio to server-side STT (e.g., Deepgram WebSocket).
4. **Groq rate limits** — Free tier is 100K tokens/day. Heavy usage may hit limits. Mitigation: sliding cache reduces redundant calls.
5. **No authentication** — API endpoints have no auth. Production would need JWT/OAuth.
6. **Campaign mode is CRUD-only** — Campaigns are created and tracked but don't initiate actual outbound voice calls (would require telephony integration like Twilio).
7. **Thread-per-request model** — OkHttp + synchronous tool calls block a thread during LLM inference. For high concurrency, consider reactive WebClient.
8. **TTS quality** — Browser Speech Synthesis is functional but sounds robotic. ElevenLabs/OpenAI TTS produces natural speech at the cost of added latency and API fees.

---

## 🛠️ Tech Stack

| Component | Technology |
|---|---|
| Backend | **Java 17, Spring Boot 3.2.5** |
| Build Tool | Maven |
| LLM | Groq (LLaMA 3.1) / OpenAI (GPT-4o) |
| Database | **MySQL 8.x** + Spring Data JPA (Hibernate) |
| HTTP Client | OkHttp 4.12 |
| STT | Browser Web Speech API |
| TTS | Browser Web Speech API |
| Frontend | Vanilla HTML/CSS/JS |
| Email | Spring Mail (Gmail SMTP, @Async) |
| WebSocket | Spring WebSocket |
| Latency | Custom LatencyMetrics service |

---

## 🗄️ Database Schema

Auto-created by Hibernate (`ddl-auto=update`):

| Table | Primary Key | Description |
|---|---|---|
| `patients` | `id` (UUID) | Patient name, phone, language, email |
| `appointments` | `id` (UUID) | Doctor, date, time, status, patient info |
| `campaigns` | `id` (UUID) | Campaign type, targets, progress |
| `patient_memory` | `patient_phone` | Persistent cross-session context |

---

## 📝 Notes

- **MySQL Required**: Ensure MySQL 8.x is running on `localhost:3306` (or switch to H2)
- **Rate Limits**: Groq free tier = 100K tokens/day. Use `llama-3.1-8b-instant` to conserve
- **Hard Refresh**: Press `Ctrl+F5` in browser after backend changes
- **Async Email**: Email notifications are sent on a background thread (`@Async` + `@EnableAsync`)
- **Auto Session End**: Session auto-terminates after booking/cancel/reschedule completes
- **Latency Logs**: Check console for `📊 Pipeline total:` and `🔧 Tool executed:` lines

---

**Built with ❤️ by 2Care.AI — Powered by Spring Boot**
"# 2care_AI_Project" 
"# 2care_AI_Project" 
