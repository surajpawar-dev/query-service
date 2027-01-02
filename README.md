# Groundly Query Service

Spring Boot service that answers a user's question from their documents. It asks
`groundly-embedding-service` for the most relevant chunks, builds a prompt grounded in them, sends it
to an Ollama chat model, and streams the answer back to the caller as Server-Sent Events,
followed by the source chunks for citations.

Each source carries a `citation` number in its metadata. Passages from the same page of the same
file share one number, and the prompt asks the model to cite them inline as `[1]`, `[2]`, so the
chat can turn each mark into a link to that page.

Search runs in two passes. The embedding service looks for chunks both by keyword (BM25) and by
meaning (vectors) and merges the two lists. This service asks it for more chunks than it needs
(`topK` × `RERANKER_CANDIDATE_MULTIPLIER`), then reranks them and keeps the best `topK`. The
default reranker needs no extra server: it scores each chunk by how many of the question's words
and word pairs it holds, plus where the search placed it. A cross-encoder model can take its place
with `RERANKER_PROVIDER=tei`.

It does not upload files, parse PDFs, create embeddings or write vectors. Those steps belong to
the other services of the Groundly.

## Where it fits

```text
groundly-ui / client ──► POST /api/v1/query/stream ──► groundly-query-service
                                                      │  POST /api/v1/embeddings/search  (groundly-embedding-service, hybrid search)
                                                      │  POST /rerank                    (optional cross-encoder reranker)
                                                      │  POST /api/chat                  (Ollama, streamed)
                                                      └─► SSE: token … token, sources, done
```

## Prerequisites

| Tool | Version | Needed for |
| --- | --- | --- |
| JDK | 21 | Building and running from source |
| Maven | none to install | The Maven wrapper (`./mvnw`, `mvnw.cmd`) downloads Maven 3.9 |
| Docker with Docker Compose v2 | Docker 24+ | The stand-ins, or Ollama |
| curl | any | The smoke test below |

For real answers you need Ollama with a chat model (`llama3.1` by default, about 5 GB) and a
running embedding service with indexed documents. For a first run you need neither: the compose
file in this folder starts stand-ins that return a fixed answer.

## Required configuration

This service needs no AWS resources, database or queue. It needs two other services and, in a
shared environment, the auth service (`groundly-auth-service`).

| Resource | Default | Locally | In a shared environment |
| --- | --- | --- | --- |
| Embedding service search API | `POST /api/v1/embeddings/search` | `embedding-stub` from this folder's compose, or `groundly-embedding-service` on port 8082 | `groundly-embedding-service` on an internal address |
| Chat model | `llama3.1` on Ollama | `llm-stub` from this folder's compose, or Ollama with `ollama pull llama3.1` | An Ollama server reachable from the service, with the model pulled. Use enough CPU or a GPU for your traffic |
| Model reranker (optional) | built-in word-match reranker (`RERANKER_PROVIDER=local`) | Not needed. To try the model one, `docker compose --profile reranker up -d` in the parent folder | A Text Embeddings Inference server running a reranker model such as `BAAI/bge-reranker-base`, on an internal address. Plan on a GPU, or about 2 CPU cores, for steady traffic |
| Auth service | `groundly-auth-service` | Off locally (`SECURITY_JWT_ENABLED=false`). The parent platform turns it on and runs the auth service on port 8084 | `groundly-auth-service` on an internal address. Login is on by default in dev, sit, uat and prod |

### Environment variables you must set

| Variable | Locally | In a shared environment | Meaning |
| --- | --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | optional (`local`) | **required**: `dev`, `sit`, `uat` or `prod` | Picks the settings profile |
| `EMBEDDING_SERVICE_BASE_URL` | optional (`http://localhost:8082`) | **required** | Embedding service address |
| `DATABASE_URL` | optional (port 5436) | **required** | JDBC URL of the Postgres that keeps saved chats, like `jdbc:postgresql://<host>:5432/query` |
| `DATABASE_USERNAME` / `DATABASE_PASSWORD` | optional (`query` / `query`) | **required** (from a secret) | Database login |
| `LLM_PROVIDER` | optional (`ollama`) | **required**: `ollama` | LLM provider |
| `LLM_BASE_URL` | optional (`http://localhost:11434`) | **required** | Ollama address |
| `LLM_MODEL` | optional (`llama3.1`) | **required** | Chat model. It must already be pulled on that Ollama server |
| `RERANKER_BASE_URL` | not needed | **required** when `RERANKER_PROVIDER=tei` | Reranker address |
| `SECURITY_JWT_ENABLED` | optional (`false`) | optional (`true` in dev, sit, uat and prod) | Require a token from the auth service on the API |
| `SECURITY_JWT_ISSUER_URI` | not needed | **required** while login is on | The auth service's `AUTH_ISSUER`, for example `https://auth.internal.example.com` |

Everything else in [Configuration](#configuration) has a working default.

## Quick start

### Option 1: run the whole platform (recommended)

From the parent `document-rag-platform` folder:

```bash
docker compose up -d --build
```

This service is then on http://localhost:8083. The parent README explains the rest of the stack.

### Option 2: run this service on its own

This folder has its own `docker-compose.yml` with two WireMock stand-ins, configured by the files
in `stubs/`:

| Container | Port | Stands in for | Returns |
| --- | --- | --- | --- |
| `query-db` | 5436 | The Postgres for saved chats | Empty database; Flyway creates the tables at startup |
| `embedding-stub` | 8082 | `groundly-embedding-service` search | One sample chunk |
| `llm-stub` | 11434 | Ollama `/api/chat` | A short streamed answer |

1. Start the stand-ins:

   ```bash
   docker compose up -d
   ```

2. Run the service from source with the `local` profile (the default). It already points at
   `localhost:8082` and `localhost:11434`.

   Linux or macOS:

   ```bash
   ./mvnw spring-boot:run -Dspring-boot.run.profiles=local
   ```

   Windows PowerShell:

   ```powershell
   .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
   ```

   To run the service in Docker too, instead of from source:
   `docker compose --profile app up -d --build`.

3. Check it is up: `curl http://localhost:8083/actuator/health`.

4. Follow [Test it](#test-it). You should see the stub answer and the stub source.

5. Stop everything: `docker compose down`.

To change what the stand-ins return, edit the JSON files in `stubs/*/mappings` and run
`docker compose restart`.

### Using a real model or a real embedding service

| To use | Do this |
| --- | --- |
| A real model | `docker compose stop llm-stub`, then `docker compose --profile ollama up -d ollama ollama-pull` (pulls `llama3.1` once; set `LLM_MODEL` for another model) |
| A real embedding service | `docker compose stop embedding-stub`, then run `groundly-embedding-service` on port 8082 (its own README shows how) |

## Configuration

Settings live in `src/main/resources/application.yml`, with profile overrides in
`application-local.yml`, `application-cloud.yml` (shared by dev, sit, uat and prod) and one small file per environment. Every setting can be overridden with an
environment variable. Copy `.env.example` to `.env` for your own values and load it into your
shell (`set -a; . ./.env; set +a` in bash) or your IDE; `.env` is git-ignored.

| Variable | Default (`local` profile) | Purpose |
| --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | `local` | `local` for your machine, `dev`, `sit`, `uat` or `prod` for a shared environment |
| `SERVER_PORT` | `8083` | HTTP port (the container uses 8080 inside) |
| `EMBEDDING_SERVICE_BASE_URL` | `http://localhost:8082` | Embedding service address |
| `EMBEDDING_SERVICE_REQUEST_TIMEOUT` | `PT30S` | Search timeout |
| `DATABASE_URL` | `jdbc:postgresql://localhost:5436/query?options=-c%20TimeZone=UTC` | Saved chats database |
| `QUERY_REWRITE_ENABLED` | `true` | Rewrite a follow-up question into a full question with the model before searching |
| `QUERY_REWRITE_TIMEOUT` | `PT15S` | How long to wait for the rewrite; after that the earlier messages and the question are searched as they are |
| `QUERY_REWRITE_HISTORY_MESSAGES` | `6` | How many of the latest earlier messages the model sees for the rewrite |
| `SAVED_ANSWERS_ENABLED` | `true` | Give the saved answer again when the same person asks the same question, with no search or model call |
| `SAVED_ANSWERS_TIME_TO_LIVE` | `PT6H` | How long a saved answer is given again; after that the question is answered afresh, so new or deleted documents are picked up |
| `DATABASE_USERNAME` / `DATABASE_PASSWORD` | `query` / `query` | Database login |
| `CONVERSATION_HISTORY_SIZE` | `12` | How many earlier messages of a saved chat are sent with each new question (0 to 12) |
| `CONVERSATION_DATABASE_THREADS` | `10` | Threads kept for database calls, so they never run on the request threads |
| `QUERY_DEFAULT_TOP_K` | `5` | Chunks retrieved when the request gives no `topK` |
| `QUERY_MAX_QUESTION_LENGTH` | `2000` | Longest accepted question |
| `QUESTION_DAILY_LIMIT` | `300` | Questions one signed-in person may ask each day; `0` turns the limit off. Admins and services have none |
| `USAGE_TIME_ZONE` | `UTC` | Where the day starts and ends for the daily limit |
| `QUERY_INCLUDE_SOURCES_BY_DEFAULT` | `true` | Send the source chunks after the answer |
| `QUERY_SEARCH_MODE` | `hybrid` | `hybrid` (keyword + vector) or `vector`. Sent to the embedding service with every search |
| `RERANKER_PROVIDER` | `local` | `local` reorders the chunks by the question's words and word pairs plus their search rank, with no extra server; `tei` uses a cross-encoder instead; `none` keeps the search order |
| `RERANKER_BASE_URL` | `http://localhost:8090` | Text Embeddings Inference address, for `tei` |
| `RERANKER_CANDIDATE_MULTIPLIER` | `4` | With a reranker, fetch `topK` × this many chunks and keep the best `topK` |
| `RERANKER_MAX_CANDIDATES` | `40` | Upper limit on chunks sent to the reranker |
| `RERANKER_REQUEST_TIMEOUT` | `PT10S` | How long to wait for the reranker |
| `RERANKER_FAIL_OPEN` | `true` | If the reranker fails, answer with the search order instead of failing the question |
| `TRANSCRIPTION_ENABLED` | `false` | Turn spoken questions into text on the server (see [Speech to text](#speech-to-text)). Off, the UI uses the browser's own recognition |
| `TRANSCRIPTION_BASE_URL` | `http://localhost:8000` | An OpenAI-compatible transcription server, without `/v1/...` |
| `TRANSCRIPTION_MODEL` | `Systran/faster-whisper-small` | Model name that server expects |
| `TRANSCRIPTION_API_KEY` | empty | Sent as a bearer token when set |
| `TRANSCRIPTION_REQUEST_TIMEOUT` | `PT60S` | How long one transcription may take |
| `TRANSCRIPTION_MAX_AUDIO_SIZE` / `TRANSCRIPTION_MAX_SECONDS` | `10MB` / `120` | Largest and longest recording accepted |
| `LLM_PROVIDER` | `ollama` | LLM provider |
| `LLM_BASE_URL` | `http://localhost:11434` | Ollama address |
| `LLM_MODEL` | `llama3.1` | Chat model |
| `LLM_REQUEST_TIMEOUT` | `PT2M` | Longest time to wait for the model |
| `LLM_TEMPERATURE` | `0.2` | Lower is more literal |
| `LLM_MAX_CONTEXT_CHARACTERS` | `12000` | Most chunk text put into one prompt |
| `SECURITY_JWT_ENABLED` | `false` (`true` in dev, sit, uat and prod) | Require a token from `groundly-auth-service` on every API call. Health and API docs stay open |
| `SECURITY_JWT_ISSUER_URI` | `http://localhost:8084` | Expected `iss` claim. Must equal `AUTH_ISSUER` on the auth service |
| `SECURITY_JWT_JWK_SET_URI` | `<issuer>/.well-known/jwks.json` | Where the public keys are, when the issuer address is not reachable from this service (in Docker, `http://auth-service:8080/.well-known/jwks.json`) |
| `SECURITY_JWT_AUDIENCE` | `groundly` | Expected `aud` claim |
| `HTTP_CONNECT_TIMEOUT` | `PT5S` | How long to wait for a connection to another service |
| `HTTP_RESPONSE_TIMEOUT` | `PT2M` | How long to wait for the first byte of an answer |
| `HTTP_MAX_CONNECTIONS` | `200` | Connections kept open to the other services |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:3000,http://localhost:5173` | Browser origins allowed to call the API directly. The UI normally calls through its proxy |
| `PLATFORM_LOGGING_SLOW_THRESHOLD` | `PT1S` | Calls slower than this are logged as slow |
| `SHUTDOWN_TIMEOUT` | `20s` | Time given to running answers before the service stops |

### Retries and circuit breakers

Calls to the embedding service, the reranker, the transcription server and the model are retried on connection failures,
timeouts and 5xx answers, with exponential backoff (`resilience4j.retry` in `application.yml`).
The model is retried only when it fails before the first token, so an answer is never streamed
twice. When half of the last 50 calls to a service fail, its circuit breaker opens for 30 seconds
and questions get `503 DEPENDENCY_UNAVAILABLE` at once instead of waiting. Breaker state shows on
`/actuator/health`.

## Login

With `SECURITY_JWT_ENABLED=true`, every API call needs `Authorization: Bearer <token>` with a
token signed by `groundly-auth-service`. Calls come from the UI. Outgoing calls: None. It passes the person's token on to the embedding service.

The service checks the signature against the auth service's public keys (fetched on the first
request and cached, so startup does not wait for the auth service), the expiry, the issuer and
the audience. Health checks, metrics and the API docs stay open.

```bash
TOKEN=$(curl -s -X POST http://localhost:8084/api/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"email":"admin@groundly.local","password":"admin12345"}' | jq -r .accessToken)
```

Then add `-H "Authorization: Bearer $TOKEN"` to the requests below. With login off (the local
default) the requests work as they are.

## Retrieval: hybrid search and reranking

1. The service asks the embedding service for chunks in `hybrid` mode: a keyword search on the
   question's words plus a vector search on the question and recent history, merged by rank.
   Exact codes, names and numbers are found even when the embedding misses them.
2. With `RERANKER_PROVIDER=tei`, it fetches more chunks than it needs (`topK` × 4, at most 40)
   and sends them with the question to a cross-encoder. The reranker reads the question and each
   chunk together and scores how well the chunk answers it. The best `topK` go into the prompt.
   Each source then shows the reranker's `score`, with the search score kept in
   `metadata.retrievalScore`.

To switch either off, set `QUERY_SEARCH_MODE=vector` or `RERANKER_PROVIDER=none`.

To try the reranker locally:

```bash
# from the parent folder: starts Text Embeddings Inference with BAAI/bge-reranker-base on port 8090
docker compose --profile reranker up -d reranker
RERANKER_PROVIDER=tei ./mvnw spring-boot:run
```

The first start downloads the model (about 1 GB).

## Test it

With the service running as in Option 1 or 2:

```bash
curl -N -X POST http://localhost:8083/api/v1/query/stream \
  -H 'Content-Type: application/json' -H 'Accept: text/event-stream' \
  -d '{"question":"When does the office open?","topK":3}'
```

PowerShell (`curl.exe`, not the `curl` alias):

```powershell
curl.exe -N -X POST http://localhost:8083/api/v1/query/stream -H "Content-Type: application/json" -d '{\"question\":\"When does the office open?\",\"topK\":3}'
```

You get `token` events with the answer, a `sources` event with the chunks used, then `done`.

## Build, test and format

```bash
./mvnw verify                                  # format check, unit and integration tests, coverage gate
./mvnw spotless:apply                          # fix formatting (google-java-format, AOSP style)
./mvnw org.owasp:dependency-check-maven:check  # known-vulnerability scan (set NVD_API_KEY)
```

`verify` also runs the integration test, which sends a question through the running service to
local stand-ins for the embedding service, the reranker and the model. It fails when
coverage drops below 80% of lines or 65% of branches. The report is in `target/site/jacoco/`.

GitHub Actions (`.github/workflows/ci.yml`) runs on every pull request and every push to `main`,
`dev`, `sit`, `uat` and `prod`:

- `verify`, an upload of the coverage report and a Docker image build
- on `main`, `dev`, `sit`, `uat` and `prod`, the image is published as
  `ghcr.io/surajpawar-dev/groundly-query-service:<branch>-<run number>` (such as `dev-42`), plus
  `sha-<commit>` and `<branch>` for the newest. Deploy the numbered tag, so a rollback is picking
  the previous number
- the dependency scan, which fails on a known vulnerability scored 7 or higher and also runs
  every Monday. A checked finding that does not apply goes in `dependency-check-suppressions.xml`
  with a note and a review date
- a Sonar analysis, when the repository has a `SONAR_TOKEN` secret and a `SONAR_HOST_URL`
  variable

## API

### Stream an answer

```http
POST /api/v1/query/stream
Content-Type: application/json
Accept: text/event-stream
```

```json
{
  "question": "What are the refund rules?",
  "mode": "ALL_DOCUMENTS",
  "topK": 5,
  "documentIds": ["bde09e5d-608d-43ad-9048-6dce424fcad0"],
  "includeSources": true,
  "history": [
    {"role": "user", "content": "Hi"},
    {"role": "assistant", "content": "Hello! Ask me about your documents."}
  ]
}
```

| Field | Rules |
| --- | --- |
| `question` | Required, up to 2000 characters |
| `mode` | Optional. `GENERAL` answers without searching the documents; any other value searches them |
| `topK` | Optional, 1 to 50 |
| `documentIds` | Optional. Limits the search to these documents |
| `includeSources` | Optional. Defaults to `QUERY_INCLUDE_SOURCES_BY_DEFAULT` |
| `history` | Optional, up to 12 earlier turns, each with `role` `user` or `assistant`. With earlier turns, the question is first rewritten into a full question for the search, so "and can I carry them over?" searches for carrying over leave days |
| `conversationId` | Optional. A saved chat to continue: its earlier messages are used in place of `history`, and the question and the finished answer are saved to it |
| `fresh` | Optional. `true` answers afresh even when the same question was answered a moment ago, and keeps the new answer in place of the old one |

Stream:

```text
event:token
data:{"type":"token","content":"Refunds","sources":null}

event:sources
data:{"type":"sources","content":null,"sources":[{"documentId":"…","chunkId":"…","content":"…","score":0.92}]}

event:done
data:{"type":"done","content":null,"sources":null,"grounding":{"score":86,"level":"STRONG","supportedSentences":3,"checkedSentences":3,"unsupported":[]}}
```

When the question belongs to a saved chat, the `done` event also carries `conversationId` and
the saved answer's `messageId`.

### Grounding score

Every answer from the documents ends with a `grounding` block that says how well the documents
back it. Each sentence of the answer is matched against the passages it was given; a sentence
counts as backed when most of its words are found in one passage. The score is 0 to 100:

| Level | Score | Meaning |
| --- | --- | --- |
| `STRONG` | 70 and up | Nearly every sentence is in the documents |
| `PARTIAL` | 45 to 69 | Some sentences go beyond them; `unsupported` lists up to three |
| `WEAK` | below 45 | Most of the answer is not in the documents |
| `NOT_FOUND` | 0 | Nothing in the documents is about the question |
| `NOT_CHECKED` | none | The answer is too short, or in another script than the documents |

Before the model is asked, the found passages must share at least one content word with the
question. A search always returns its closest passages, even unrelated ones, so when none match
the answer is a plain "I couldn't find this in your documents" with level `NOT_FOUND`, instead of
a guess. That answer is not kept for repeat questions, so a later upload can answer it. The check
runs on text alone: no extra model call, and the same answer always gets the same score. Saved
chats and shared links keep the score with each answer. General AI answers have none.

### Claim checker

`POST /api/v1/claims/check` checks pasted text (a paragraph, report or email) against the
documents, one sentence at a time. Send `{"text": "...", "documentIds": [...]}`; leave
`documentIds` out to check against every document. Each sentence is searched on its own and
compared with the passages found:

| Verdict | When |
| --- | --- |
| `SUPPORTED` | A passage sentence shares most of its words, with the same numbers and the same yes or no |
| `CONTRADICTED` | A passage on the same point gives another number ("3, not 5") or says the opposite |
| `NOT_FOUND` | No passage says it |
| `NOT_CHECKED` | Too short to check, such as a greeting |

Every checked sentence comes back in order with a one-line `reason` and, when something was found,
its `source` (file, page, the closest sentence as `quote`, and the whole passage). Numbers written
as digits or words ("three", "3") are the same number. A check takes up to 30 sentences and 6,000
characters, and counts as one question toward the daily limit. The comparison is word-based, so a
claim reworded with other words may come back as not found.

### Repeat questions

When the same person asks the same question again, the answer kept from the first time is sent
straight back, with its sources, and nothing is searched or sent to the model. The `done` event
then carries `savedAt`, when the answer was first given:

```text
event:done
data:{"type":"done","content":null,"sources":null,"savedAt":"2026-12-31T18:11:00.391Z"}
```

- **Same question:** case, extra spaces and the punctuation at the end are ignored. The mode, the
  documents searched, `topK` and `includeSources` must match.
- **Never shared:** each person's saved answers are their own.
- **Follow-ups:** a question with earlier messages, sent in `history` or from a saved chat, is
  always answered afresh, since its answer depends on those messages.
- **Answering afresh:** send `"fresh": true`. A thumbs down on an answer also drops its saved
  copies.
- **How long:** answers are kept for `SAVED_ANSWERS_TIME_TO_LIVE` (6 hours by default), then the
  question is answered afresh, so documents uploaded or deleted since are picked up.

### Saved chats

Each person sees only their own chats. With login off, every chat belongs to one local owner.

| Method and path | What it does |
| --- | --- |
| `GET /api/v1/conversations?page=0&size=20` | Your chats, most recently used first |
| `POST /api/v1/conversations` | Starts a chat. Body `{"title": "..."}` is optional; without a title the first question names it |
| `GET /api/v1/conversations/{id}` | A chat with every message and its sources, oldest first |
| `PATCH /api/v1/conversations/{id}` | Renames it, body `{"title": "..."}` |
| `DELETE /api/v1/conversations/{id}` | Deletes it, its messages and their ratings |
| `PUT /api/v1/conversations/{id}/messages/{messageId}/feedback` | Rates an answer, body `{"rating": "UP" or "DOWN", "comment": "..."}`. The comment is optional (up to 1000 characters). Rating again replaces the earlier rating |
| `DELETE /api/v1/conversations/{id}/messages/{messageId}/feedback` | Takes the rating back |
| `GET /api/v1/feedback?rating=DOWN&page=0&size=20` | Your ratings, newest first, optionally only ups or downs |

Each rating is saved with the question, the answer, its sources and the best search score
(`topScore`), so poor answers can be reviewed later without opening the chat. A chat read with
`GET /api/v1/conversations/{id}` shows each rated answer's `feedback`. The metric
`query.feedback`, tagged `rating=UP` or `rating=DOWN`, counts ratings as they are given.

The metric `query.rewrite`, tagged `outcome=rewritten` or `outcome=fell_back`, counts how often
follow-ups were rewritten.

Health and metrics: `/actuator/health`, `/actuator/info`, `/actuator/prometheus`. API docs:
`/swagger-ui.html`.

### Answers a new version affects

When a document gets a new version, these find the answers that were built from the old one.

| Method and path | What it does |
| --- | --- |
| `POST /api/v1/answers/affected` | Body `{"documentId": "<old version id>", "changedSentences": ["..."]}`. Lists your chat answers and saved answers whose sources came from that version |
| `DELETE /api/v1/answers/saved?documentId=<old version id>` | Forgets your saved answers built from it, so the next ask gets a fresh answer. Returns `{"forgotten": 2}` |

```json
{
  "answers": [{
    "kind": "CHAT",
    "conversationId": "...", "messageId": "...", "title": "Remote days",
    "question": "How many days a week can I work remotely?",
    "answer": "Up to three days a week [1].",
    "answeredAt": "2027-01-01T09:40:00Z",
    "usedChangedPart": true,
    "changedSentence": "Employees may work remotely up to three days a week."
  }],
  "affected": 1,
  "unaffected": 0
}
```

`changedSentences` are the old version's sentences that changed or went away, as
`GET /documents/{id}/changes` on the processing service lists them (up to 300). An answer
`usedChangedPart` when a passage it used holds one of them and that sentence is either the whole
passage or shares at least two words with the question and answer; `changedSentence` names the
closest one. With no sentences every answer from the document counts. Saved answers are listed
once per question. Affected answers come first, then newest; at most 50 of each kind. Each person
sees only their own answers.

### Answer watch

A person can watch a question. Groundly answers it once, then asks it again when the documents
may have changed, and keeps the answer before next to the new one when the words change.

| Method and path | What it does |
| --- | --- |
| `GET /api/v1/watches` | Your watched questions, changed and unseen ones first |
| `POST /api/v1/watches` | Body `{"question": "...", "mode": "ALL_DOCUMENTS", "documentIds": []}`. Answers the question and starts watching it (201) |
| `POST /api/v1/watches/check?force=false` | Asks your watched questions again. Without `force`, only the ones not checked in the last `recheck-after` |
| `POST /api/v1/watches/{id}/seen` | Marks a changed answer as seen; the answer before stays for reference |
| `DELETE /api/v1/watches/{id}` | Stops watching (204) |

A check first runs only the search. When the passages it finds are the same as last time, nothing
more happens, so a check is cheap. When they differ, the question is answered again; a change is
recorded only when the answer's words differ, ignoring case, spacing and citation numbers. A
question the documents did not cover changes as soon as an upload covers it. `/check` returns
`{"watches": [...], "checked": 2, "changed": 1}`, where `changed` counts answers with a change not
yet seen. Each person sees only their own watches; a watch that belongs to someone else is a 404.

| Setting | Default | Meaning |
| --- | --- | --- |
| `ANSWER_WATCHES_PER_PERSON` | `25` | Most questions one person can watch; one more is a 409 `WATCH_LIMIT_REACHED` |
| `ANSWER_WATCHES_RECHECK_AFTER` | `PT2M` | How long before an unforced check asks a question again |

The metric `query.watches.checked` counts checks by `outcome`: `same`, `refreshed` (new passages,
same answer), `changed` and `failed`. A failed check keeps the last answer.

### Sharing a chat

The owner of a chat can make a read-only link to it. The link holds a copy of the chat as it was
when it was shared, so questions asked afterwards stay private until the owner updates the link.

| Method and path | What it does |
|---|---|
| `POST /api/v1/conversations/{id}/share` | Makes the link, or updates it to show the chat as it is now. Body: `{"audience": "ANYONE"}` or `"SIGNED_IN"` |
| `GET /api/v1/conversations/{id}/share` | The chat's link. `chatMessages` above `sharedMessages` means the link is behind |
| `GET /api/v1/shares` | All of the caller's links, for a "manage shared links" page |
| `PATCH /api/v1/shares/{token}` | Changes who can open the link, without taking a new copy |
| `DELETE /api/v1/shares/{token}` | Removes the link |
| `GET /api/v1/shared/{token}` | Opens a link. No sign-in needed for `ANYONE`; `SIGNED_IN` needs a valid token |
| `POST /api/v1/shared/{token}/continue` | Copies the shared chat into the caller's own chats. Needs a sign-in |

What a link shows: the title, the questions and answers, and for each source only the quoted
passage, the file name and the page. Document and passage ids are replaced by stand-ins that
open nothing, and nothing names the owner. Tokens are 192 random bits. Deleting the chat
removes its link.

### Errors

Every error is an RFC 7807 problem (`application/problem+json`) with a stable `code`:

```json
{
  "type": "urn:groundly:problem:question-too-long",
  "title": "The question is too long",
  "status": 400,
  "detail": "The question can have at most 2000 characters",
  "instance": "/api/v1/query/stream",
  "code": "QUESTION_TOO_LONG",
  "correlationId": "4f1c…",
  "timestamp": "2026-12-31T10:00:00Z"
}
```

| Code | Status | When |
| --- | --- | --- |
| `VALIDATION_FAILED` | 400 | The body breaks a rule above; `errors` lists the fields |
| `QUESTION_TOO_LONG` | 400 | The question is longer than `QUERY_MAX_QUESTION_LENGTH` |
| `UNAUTHORIZED` | 401 | Login is on and the token is missing or invalid |
| `NOT_AN_ANSWER` | 400 | A rating was sent for a question, not an answer |
| `CONVERSATION_NOT_FOUND` | 404 | The chat does not exist or belongs to someone else |
| `ANSWER_NOT_FOUND` | 404 | The answer is not in that chat |
| `QUESTION_LIMIT_REACHED` | 429 | The person has asked all `QUESTION_DAILY_LIMIT` questions for today; `detail` says when they can ask again |
| `NOTHING_TO_CHECK` | 400 | The text to check has no sentences |
| `TOO_MANY_CLAIMS` | 400 | The text has more than 30 sentences; `detail` says how many |
| `SHARE_NOT_FOUND` | 404 | The share link does not exist or was removed |
| `SHARE_SIGN_IN_REQUIRED` | 401 | The link is for signed-in people only |
| `NOTHING_TO_SHARE` | 400 | The chat has no messages yet |
| `SIGN_IN_REQUIRED` | 403 | A service, or a call with login off, asked for a person's own data |
| `TRANSCRIPTION_DISABLED` | 404 | A recording was sent while `TRANSCRIPTION_ENABLED` is off |
| `AUDIO_EMPTY` | 400 | The recording had no bytes |
| `AUDIO_TOO_LARGE` | 413 | The recording is bigger than `TRANSCRIPTION_MAX_AUDIO_SIZE` |
| `AUDIO_TYPE_NOT_SUPPORTED` | 415 | The file is not WebM, Ogg, MP4, MP3 or WAV audio |
| `EMBEDDING_SEARCH_FAILED`, `RERANK_FAILED`, `LLM_STREAM_FAILED`, `TRANSCRIPTION_FAILED` | 502 | That service kept failing after retries |
| `DEPENDENCY_UNAVAILABLE` | 503 | A circuit breaker is open |

Errors on `/api/v1/query/stream` are sent as `application/problem+json` too, even when the
request only accepts `text/event-stream`, so the caller can always read the reason.

### Usage

`GET /api/v1/usage` returns how many questions the caller asked today:

```json
{ "questionsToday": 12, "questionLimit": 300, "resetsAt": "2027-01-01T00:00:00Z" }
```

A limit of `0` means the caller has none (an admin, a service, or anyone while login is off).
Counts are kept per person and day in the `daily_usage` table, one atomic step per question, and
counts older than a month are cleared.

### Download or delete your own data

`GET /api/v1/me/data` returns everything this service keeps for the signed-in person: every chat
with its messages, answer ratings, shared links (without the secret part of the link), watched
questions and daily question counts. The response is never cached.

`DELETE /api/v1/me/data` deletes all of it in one transaction and says how much went:

```json
{ "chats": 4, "feedback": 2, "watchedQuestions": 1 }
```

It is safe to call again. Only a person's own sign-in works here: a service token gets
`403 SIGN_IN_REQUIRED`, and so does any call while login is off, so the shared local chats can't be
wiped this way. The UI calls this as part of deleting an account.

### Speech to text

The UI turns spoken questions into text with the browser's own speech recognition. For browsers
without it, or for better Hindi, turn on `TRANSCRIPTION_ENABLED` and point
`TRANSCRIPTION_BASE_URL` at any server with an OpenAI-compatible `/v1/audio/transcriptions`
endpoint (faster-whisper-server, whisper.cpp's server, LocalAI).

`GET /api/v1/transcriptions/config` tells the UI whether it is on:

```json
{ "enabled": true, "maxSeconds": 120, "maxBytes": 10485760 }
```

`POST /api/v1/transcriptions` takes a multipart form with the recording as `audio` and, optionally,
the browser's language as `language` (`hi-IN` is sent on as `hi`), and returns the text:

```bash
curl -s http://localhost:8083/api/v1/transcriptions -H "Authorization: Bearer $TOKEN" \
  -F "audio=@question.webm;type=audio/webm" -F language=hi-IN
# {"text":"किराया हर महीने कब तक जमा करना होता है?"}
```

Send `X-Correlation-Id` to follow one question through the logs of every service; the service
makes one up when it is missing and returns it in the response.

### Slack app

With `SLACK_ENABLED=true`, people ask their documents from Slack: `/groundly How many leave days
do I get?` answers in the channel, and a message that mentions the app is answered in its thread.
Each answer keeps its citations, lists the passages it came from with file and page, and shows how
well the documents back it, such as `Backed by your documents · 92/100 · 2 of 2 sentences found in
the sources`.

| Endpoint | What Slack sends there |
|---|---|
| `POST /api/v1/slack/commands` | the slash command, as a form |
| `POST /api/v1/slack/events` | the address check when the app is set up, then `app_mention` events |

Both are open to the internet and guarded by Slack's signature instead of a login: every request
must carry `X-Slack-Signature`, an HMAC-SHA256 of `v0:<timestamp>:<body>` with the app's signing
secret, and a timestamp under `SLACK_MAX_REQUEST_AGE` old. Anything else gets `401`. Slack needs a
reply within three seconds, so the command is acknowledged at once and the answer follows at the
command's `response_url`, which must start with `SLACK_RESPONSE_URL_PREFIX`. At most
`SLACK_MAX_CONCURRENT_ANSWERS` answers run at once; past that people are asked to try again. An
event Slack sends twice is answered once, and messages from bots, this app's own included, are
never answered.

The app answers as one Groundly account. With login on, set `SLACK_GROUNDLY_API_KEY` to a personal
API key of that account: it is swapped at `SLACK_AUTH_BASE_URL` for a short access token, kept until
a minute before it ends. The app sees only that account's documents, is never an admin, and its
questions count toward that account's daily limit. Questions from Slack aren't saved as chats.

| Variable | Default | What it does |
|---|---|---|
| `SLACK_ENABLED` | `false` | Turns the endpoints on; off, they are `404` |
| `SLACK_SIGNING_SECRET` | | The app's signing secret; needed |
| `SLACK_BOT_TOKEN` | | The app's `xoxb-` token; needed for mentions |
| `SLACK_GROUNDLY_API_KEY` | | The account the app answers as; needed with login on |
| `SLACK_AUTH_BASE_URL` | `http://localhost:8084` | Where the auth service is |
| `SLACK_API_BASE_URL` | `https://slack.com/api` | Slack's Web API |
| `SLACK_RESPONSE_URL_PREFIX` | `https://hooks.slack.com/` | The only address a command's answer goes to |
| `SLACK_MAX_REQUEST_AGE` | `PT5M` | Older signed requests are refused |
| `SLACK_ANSWER_TIMEOUT` | `PT2M` | Longest one answer may take |
| `SLACK_MAX_CONCURRENT_ANSWERS` | `8` | Answers worked on at once |
| `SLACK_TOP_K` | `8` | Passages searched for each question |
| `SLACK_COMMAND_ANSWERS_IN_CHANNEL` | `true` | `false` shows a command's answer only to whoever asked |
| `SLACK_APP_URL` | | Linked under each answer as "Open Groundly" |

Setting up the app in Slack is in the [platform README](https://github.com/surajpawar-dev/document-rag-platform#slack-app).

## Tracing and metrics

- **Traces:** spans go over OTLP when `TRACING_EXPORT_ENABLED=true`, to
  `OTLP_TRACING_ENDPOINT` (default `http://localhost:4318/v1/traces`).
  `TRACING_SAMPLING_PROBABILITY` (default `1.0`) sets the share of requests traced.
- **What is traced:** calls to other services carry the trace on. Health checks, metric scrapes
  and login checks are left out.
- **Logs:** each log line shows `[traceId-spanId]`.
- **Metrics:** Prometheus metrics are at `/actuator/prometheus`, with a latency histogram for
  every endpoint. `query_saved_answers_total{result="hit"}` and `{result="miss"}` count repeat
  questions answered from a saved answer and questions answered afresh.

The platform repo runs Jaeger, Prometheus and a Grafana dashboard with
`docker compose --profile observability up -d`.

## Troubleshooting

| What you see | What to check |
| --- | --- |
| `Connection refused` to `localhost:8082` | The embedding service (or `embedding-stub`) is not running |
| `Connection refused` to `localhost:11434` | Ollama (or `llm-stub`) is not running |
| `model "llama3.1" not found` | Pull it: `docker compose exec ollama ollama pull llama3.1`, or `ollama pull llama3.1` on your machine |
| The answer says no relevant context was found | No documents are indexed yet, or `documentIds` names a document that is not `INDEXED` |
| The first answer takes a long time | Ollama loads the model on the first request. Later answers are faster |
| `400 Bad Request` | The body breaks one of the rules in the table above. The response says which field |
| Log says `Reranker failed, keeping the search order` | The reranker is not running or is slow. Check `RERANKER_BASE_URL`, raise `RERANKER_REQUEST_TIMEOUT`, or set `RERANKER_PROVIDER=none` |
| `502` with `RERANK_FAILED` | Same as above, with `RERANKER_FAIL_OPEN=false` |
| `503` with `DEPENDENCY_UNAVAILABLE` | A service failed often enough to open its circuit breaker. Fix that service; questions go through again within 30 seconds |
| `port is already allocated` from `docker compose up` | Another stack (the parent's, or another service's) uses 8082 or 11434. Stop it with `docker compose down` in that folder |
| `401` on every call | Login is on and the token is missing, expired (15 minutes by default) or from another issuer. Sign in again, and check that `SECURITY_JWT_ISSUER_URI` and `SECURITY_JWT_AUDIENCE` match `AUTH_ISSUER` and `AUTH_AUDIENCE` on the auth service |

## Higher environments

Run with `SPRING_PROFILES_ACTIVE` set to `dev`, `sit`, `uat` or `prod`. Each starts from the `cloud` profile, which has no local defaults and reads its settings file from S3 (see `config/s3` in the platform repo), so set
`EMBEDDING_SERVICE_BASE_URL`, `LLM_PROVIDER`, `LLM_BASE_URL` and `LLM_MODEL`. Login should be on
(`SECURITY_JWT_ENABLED=true`, with `SECURITY_JWT_ISSUER_URI` set to
the auth service's `AUTH_ISSUER`).

- Keep the query, embedding and LLM traffic on internal addresses.
- Don't log raw questions if they can hold sensitive data.
- Watch retrieval latency, model latency, stream failures and answers with no context.
- With a reranker, run it next to the service (a GPU helps) and watch its latency; keep
  `RERANKER_FAIL_OPEN=true` so a slow reranker does not stop answers.

To move to another LLM (for example Amazon Bedrock), add a new `LlmClient` implementation behind
the existing interface. The public API does not change.
