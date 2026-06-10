# InterReview — 面试刷题助手

Full-stack interview practice app: AI-powered question extraction from Markdown notes, FSRS spaced-repetition review.

## Project

- **Backend**: Java 17, Spring Boot 3.5, Maven — `backend/`
- **Frontend**: Vue 3, TypeScript, Vite, Pinia, Element Plus — `frontend/`
- **Database**: PostgreSQL 16 + pgvector (pgvector/pgvector:pg16)
- **Cache**: Redis 7
- **Entry point**: `backend/.../InterReviewApplication.java` / `frontend/src/app/main.ts`
- **Docker**: `docker compose up` (nginx reverse proxy at `:8081`, backend at `:8080` internal)

## Commands

```bash
# Backend
cd backend
./mvnw compile                                    # compile
./mvnw test                                       # run tests (needs running PostgreSQL+Redis or overrides)
./mvnw spring-boot:run                            # start dev server (:8080)

# Backend (Docker)
mvn -B -DskipTests package                        # build JAR
docker compose up backend                         # run in Docker

# Frontend
cd frontend
npm install                                       # install deps
npm run dev                                       # Vite dev server (:5173, proxies /api → :8080)
npm run build                                     # typecheck + vite build
npm run typecheck                                 # vue-tsc --noEmit only

# Full stack
docker compose up                                 # postgres + redis + backend + frontend (:8081)
```

## Architecture

```
backend/src/main/java/com/gorway/interreview/
  config/      — SecurityConfig, AppProperties (@ConfigurationProperties), BeanConfig, CacheConfig
  auth/        — AppUser, AuthController, AuthService, JwtService, JwtAuthenticationFilter,
                 TokenDenylistService (Redis), RefreshTokenSession (rotation), CaptchaService
  common/      — ApiException, Result<T>, GlobalExceptionHandler, TraceIdFilter, RedisRateLimitService
  source/      — ImportService (async doc→questions pipeline), ImportController, MarkdownSegmenter
  ai/          — ChatModelClient→DeepSeekChatModelClient, EmbeddingClient→HttpEmbeddingClient,
                 QuestionExtractionService (AI→rule fallback), QuestionMergeDecisionService
  question/    — Question, QuestionEmbedding, QuestionVectorRepository (pgvector via JdbcTemplate)
  practice/    — PracticeController, PracticeService, StudyPlanPracticeService (daily-plan mode),
                 ReviewScheduler (FSRS), ReviewCard, ReviewLog
  topic/       — Topic, TopicTreeCache, TopicController
  storage/     — StorageService→AliyunOssStorageService, StorageController, ObjectKeyGenerator

frontend/src/
  api/         — http.ts (axios instance, 401→refresh→retry), domain API modules
  stores/      — Pinia: auth (access token in memory), practice, import, topic
  router/      — Vue Router with guards (silent refresh on page load, auth/guestOnly meta)
  pages/       — auth/, documents/, practice/, profile/, upload/
  components/  — auth/, markdown/, practice/, topic/, upload/
  composables/ — usePracticeShortcuts, useRequestStatus, useTheme
  types/       — TypeScript types + ApiResult<T>/ApiError envelope matching backend
```

**Key flows**:
1. **Auth**: register→email verify code (Redis)→login→short-lived access token (Bearer) + refresh token (HttpOnly cookie, rotation). Logout denies both.
2. **Import**: Upload Markdown→async job (segment→AI extract/rule fallback→dedup by canonical key + semantic merge→topic attach→review card create). Frontend polls job status.
3. **Practice**: Two modes: (a) free-form `PracticeService` picks next due card via sorted candidates, (b) `StudyPlanPracticeService` daily-plan mode with new/due quota splitting.

## Conventions

### Backend (Java)
- **Null-safety**: No Lombok `@NonNull`; rely on manual null checks. Records for DTOs.
- **Error handling**: Throw `ApiException` (or static factories like `ApiException.notFound(...)`) — never return error codes. Global handler maps to `Result<T>`.
- **Transactions**: `@Transactional` on service write methods, `readOnly=true` on reads. `TransactionTemplate` for async import pipeline.
- **User isolation**: All entities carry `userId` UUID; all queries filter by it. Use `SecurityUtils.currentUserId()`.
- **Redis resilience**: All Redis ops wrapped in try-catch returning safe defaults (rate limiter allows, cache misses).
- **Migrations**: Flyway in `db/migration/`. JPA `ddl-auto: validate`. New migration files follow `V<seq>__description.sql`.
- **Configuration**: App-specific props under `app.*` in `AppProperties`; secrets via env vars.
- **Testing**: H2 in test profile. Test doubles in same package as the interface. Use `@DataJpaTest` for repos.

### Frontend (Vue 3 / TS)
- **State**: Pinia stores. Access token in memory only (never localStorage). Loading/submitting flags with try/finally.
- **API**: All calls through `api/http.ts` (returns unwrapped `data`, throws `ApiError`). Callers catch and use `showApiError()`.
- **Types**: `import type` for type-only imports. Enums as string literal unions (e.g. `MemoryGrade = 'AGAIN' | 'HARD' | ...`).
- **Components**: `<script setup lang="ts">`, typed props/emits. Element Plus for UI. Scoped CSS where practical.
- **Router**: `meta.requiresAuth` for protected pages, `meta.guestOnly` for login/register. Lazy-loaded routes.
- **Security**: DOMPurify for all rendered markdown. No `v-html` without sanitization. CSP headers in nginx.

## Notes

- `frontend/src/composables/useMarkdownPreview.ts` and `usePolling.ts` are dead code — safe to remove.
- `backend/.../CacheConfig.java` creates a RedisCacheManager not used by any `@Cacheable` — dead infrastructure.
- The JWT secret must be ≥32 characters; shorter secrets are silently padded (dangerous — reject at startup instead).
- Azure/generic OpenAI providers can be added by implementing `ChatModelClient` / `EmbeddingClient` interfaces.
