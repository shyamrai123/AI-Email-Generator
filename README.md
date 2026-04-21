# Email Generation Service

AI-powered email generation microservice using **Groq LLM** + **RAG** (Pinecone vector store + HuggingFace embeddings).

---

## Architecture

```
Angular Frontend (memory-only access token + HttpOnly refresh token)
        │
        ▼  Bearer JWT
┌───────────────────────────────────────────────────────────┐
│  Email Generation Service  (port 8080)                    │
│                                                           │
│  JwtAuthFilter ──► SecurityConfig (role-based)            │
│                                                           │
│  EmailController                                          │
│      │                                                    │
│      ▼                                                    │
│  EmailGenerationService                                   │
│      ├── PineconeRagService ◄── EmbeddingService          │
│      │       (HuggingFace all-MiniLM-L6-v2)              │
│      │       (Pinecone top-K retrieval)                   │
│      │                                                    │
│      ├── GroqLlmService  (llama3-70b-8192)                │
│      │   OpenAI-compatible /v1/chat/completions           │
│      │                                                    │
│      └── LlmResponseParser  (JSON + fence stripping)      │
│                                                           │
│  EmailLogRepository (JPA audit log)                       │
└───────────────────────────────────────────────────────────┘
```

---

## Environment Variables

| Variable               | Description                                      |
|------------------------|--------------------------------------------------|
| `GROQ_API_KEY`         | Groq API key (from console.groq.com)             |
| `HF_API_KEY`           | HuggingFace API token (free tier)                |
| `PINECONE_API_KEY`     | Pinecone API key                                 |
| `PINECONE_INDEX_HOST`  | Full Pinecone index host URL                     |
| `PINECONE_INDEX_NAME`  | Index name (default: `email-rag-index`)          |
| `PINECONE_ENVIRONMENT` | Pinecone cloud region (default: `us-east-1-aws`) |
| `JWT_SECRET`           | Shared secret — must match auth service          |

Copy `.env.example` → `.env` and fill in values.

---

## Roles & Access Control

| Role         | Single Generate | Bulk Generate | Department Scope     |
|--------------|-----------------|---------------|----------------------|
| `ROLE_USER`  | ✅               | ❌             | Own department only  |
| `ROLE_MGR`   | ✅               | ✅             | Department-level     |
| `ROLE_ADMIN` | ✅               | ✅             | Full access          |
| `ROLE_ORG`   | ✅               | ✅             | Full access          |

### Pinecone Namespace Scoping

| Role         | Namespaces Accessible                                         |
|--------------|---------------------------------------------------------------|
| `ROLE_USER`  | `emails`, `templates`                                         |
| `ROLE_MGR`   | `clients`, `products`, `emails`, `templates`                  |
| `ROLE_ADMIN` / `ROLE_ORG` | `clients`, `products`, `brand`, `policies`, `emails`, `templates` |

---

## API Reference

### Generate Email
```
POST /api/v1/emails/generate
Authorization: Bearer <JWT>
Content-Type: application/json

{
  "purpose": "Follow up with client about Q3 proposal",
  "recipientContext": "Sarah, Head of Procurement at Acme Corp",
  "tone": "professional",
  "additionalInstructions": "Keep it under 150 words",
  "targetWordCount": 120
}
```

**Response:**
```json
{
  "subject": "Following Up on Q3 Proposal",
  "body": "Dear Sarah, ...",
  "toneUsed": "professional",
  "wordCount": 118,
  "spamScore": 0.03,
  "ragFallback": false,
  "generatedBy": "Groq",
  "model": "llama3-70b-8192",
  "latencyMs": 1240
}
```

### Bulk Generate (MGR/ADMIN)
```
POST /api/v1/emails/bulk
Authorization: Bearer <JWT with ROLE_MGR or ROLE_ADMIN>

{
  "requests": [{ "purpose": "..." }, { "purpose": "..." }],
  "failFast": false
}
```

### History
```
GET /api/v1/emails/history?page=0&size=20
GET /api/v1/emails/history/{id}
```

### Ingest Documents (ADMIN only)
```
POST /api/v1/ingestion/document
{
  "documentId": "product-catalog-v3",
  "text": "Full document text...",
  "namespace": "products",
  "metadata": { "category": "SaaS", "version": "3" }
}

POST /api/v1/ingestion/batch
{
  "items": [{ "documentId": "...", "text": "...", "namespace": "..." }]
}
```

### Health
```
GET /api/v1/health           → liveness probe
GET /api/v1/health/llm       → Groq connectivity check
GET /api/v1/health/status    → full component summary
```

---

## Run Locally

```bash
# 1. Copy env file
cp .env.example .env
# edit .env with real keys

# 2. Build
mvn clean package -DskipTests

# 3. Run via Docker Compose
docker-compose up --build

# 4. Or run directly
java -jar target/email-generation-service-1.0.0.jar
```

---

## Configuration

| Property                  | Default                              |
|---------------------------|--------------------------------------|
| `groq.model`              | `llama3-70b-8192`                    |
| `groq.timeout.seconds`    | `30`                                 |
| `groq.retry.max`          | `2`                                  |
| `huggingface.model`       | `sentence-transformers/all-MiniLM-L6-v2` |
| `pinecone.top.k`          | `5`                                  |
| `ingestion.schedule.cron` | `0 0 2 * * ?` (2 AM daily)          |

---

## Fallback Behaviour

- **Pinecone unreachable** → `ragFallback: true` in response, email generated directly from Groq without context
- **Groq fails** → retried up to `groq.retry.max` times with exponential backoff, then `500` error returned
- **Audit log failure** → logged as WARN, never blocks the API response

---

## Security Notes

- JWT validated **locally** using shared `JWT_SECRET` — no Feign auth calls
- Angular frontend uses **memory-only access token** + **HttpOnly refresh token cookie**
- CORS configured to `allowCredentials: true` for cookie-based refresh flow
- All non-public endpoints require valid JWT
- `ROLE_USER` department boundary enforced server-side regardless of request body
