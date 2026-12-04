# ADR-014: Structured AI Queries with Java Orchestration

- Status: Accepted
- Date: 2026-11-13
- Amended: 2026-12-04 to compose answers from verified results
- Refines: ADR-011 (replaces fixed prompt grounding, caching and provider timeout)

## Context

Users ask for movies, cinemas and schedules on specific future dates. The previous fixed today/tomorrow prompt snapshot cannot answer these queries reliably. The owner requests structured output followed by Java-controlled API calls.

## Decision

Keep the existing stateless `ai-service`, chat route, and `message` response field. For common questions that ask for the duration of an explicitly named movie, Java builds a catalog query directly from the title. Other questions use JSON mode and `BeanOutputConverter<CatalogQuery>` schema instructions. Request no extra reasoning for extraction and low reasoning effort for answer composition from compatible OpenRouter models. Accept a single JSON object or an object wrapped in one Markdown code fence. Parse with strict Jackson validation, rejecting unknown properties, invalid enums/dates and trailing tokens. Log the extraction outcome and intent without logging prompts or raw model output. Extraction provider errors retain `503 AI_PROVIDER_UNAVAILABLE`. Empty, incomplete or invalid model output asks the user to retry before any owner call.

Java validates intent, filter length and control characters, date ordering and time ranges. Supported intents are MOVIES, CINEMAS, SHOWTIMES, GREETING, CLARIFY and UNSUPPORTED. Empty strings in model output are treated as absent values before typed validation. Wrong-intent filters are rejected rather than silently discarded. The extractor uses the prior user turns to carry forward applicable filters in follow-up questions. History remains bounded client input and does not serve as authoritative catalog data. Model extraction can still misunderstand a question; enum/schema validation does not prove semantic understanding.

Java alone calls these fixed public GET routes, using encoded query values:

- `movie-service`: `/api/v1/movies?status=&query=&genre=` for published movies and real IDs.
- `cinema-service`: `/api/v1/cinemas` for city/name matching against real cinemas, including normalized Vietnamese city aliases.
- `cinema-service`: `/api/v1/showtimes?date=&movieId=` once per requested day. `movieId` is supplied only when exactly one real movie matches; otherwise Java filters the returned schedule against real movie/cinema IDs.

MOVIES loads only movies; CINEMAS loads only cinemas. SHOWTIMES loads movies, cinemas and at most eight daily schedules, stopping early on no matches. Dates default to today in `ai.catalog.timezone` (Asia/Ho_Chi_Minh); dates must be today or later, within 90 days, and span at most eight inclusive days. Time filters are inclusive and evaluated in each cinema's timezone. Past-start, unpublished and unknown-reference showtimes are excluded. Cross-midnight ranges require clarification. No URL, SQL, remote ID or operation supplied by a model is executed.

After a successful search with usable results, Java sends the current question and a bounded snapshot of verified API facts to the model. The model writes the user-facing answer, with instructions to preserve names, dates, times, durations and prices and treat data as input. Java adds the seat and price notice for schedule results. On a failed, empty or oversized composition, Java returns its deterministic rendering of the verified results. Empty searches, clarification, greetings, unsupported intents and owner failures return direct responses with no second model call. Results retain the existing bounds and 4000-character history-message limit, and disclose truncation. Movie facts include duration and, for one named match, a bounded synopsis. Catalog reads are fresh per query and owner failures discard partial schedules.

Chat responses include up to six cards derived from movie and showtime matches in the verified snapshot. The cards use IDs and poster URLs from the owner APIs and remain available when answer composition falls back to Java. The frontend builds links to its movie and seat-selection routes and sends only the latest 30 text messages as history.

Use a 20-second SDK timeout for extraction and a 10-second SDK timeout for composition, with no retries. Each owner request has a 1-second connect and 2-second read timeout, with at most ten owner requests per turn. The gateway retains its 60-second AI timeout. These individual timeouts bound normal network waiting. DNS or transport delays can extend it.

## Consequences

- No new service, database, schema, Kafka role, vector store or persistent conversation memory.
- No booking/payment/seat-availability calls or mutations. Java cannot execute such an operation even if extraction is wrong.
- Model output controls bounded public search filters only; factual answer content comes from owning APIs.
- Chat remains temporarily unauthenticated; production authentication and request limits are still outstanding.
- AI module restores focused JUnit/Spring Boot tests only. Run `mvn -pl services/ai-service test -Dmaven.test.skip=false`; no live provider, model download, Docker or database is needed.

## Verification scope

Tests cover structured parsing, malformed/unexpected output, history, bounded query dispatch, date/time/city filtering, unsupported intents, owner failure versus empty results, public adapter contracts, disabled/fake-key startup, model composition after API reads and fallback on composition failure. Tests use fake model responses. Live-model accuracy requires separate evaluation.
