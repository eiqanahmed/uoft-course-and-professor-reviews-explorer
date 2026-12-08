# UofT Course and Professor Review Explorer

Search UofT courses and professors, compare instructors for the same course, and explore the student reviews behind the scores.

The frontend uses Next.js, React, TypeScript, and Tailwind CSS. A Java 17 Spring Boot API serves the data from PostgreSQL on Neon or from local CSVs. Python scripts collect and clean review data and export the trained model artifacts used by the backend.

## What the app does

- **General search** accepts course codes, professor names, departments, and natural-language phrases. Text matching uses TF-IDF to find relevant review evidence.
- **Detailed search** filters by course code, professor name, minimum difficulty, or minimum Student Experience Score.
- **Course and professor details** show scores on animated 1–5 gauges, direct review comparisons, representative reviews, and recurring themes. Each theme includes a sentiment label and an example comment. Theme sentiment averages a rule-based score over full comments that mention the topic.
- **Student Experience Score** uses observed evidence for courses with at least 15 reviews and can blend observed evidence with a regression model below that threshold. Same-course professor comparisons use direct review evidence. Professor Quality across courses uses Bayesian averaging.
- **Unseen course/professor pairs** can receive a regression-model score when the course has review data. Gemini can separately summarize related reviews from the course and the professor's other courses. The score appears while the summary loads.

## Run locally

Install Java 17 or newer, Maven, and Node.js with npm. Start each service in its own terminal from the repository root.

```bash
cd backend
mvn spring-boot:run
```

```bash
cd frontend
npm ci
npm run dev
```

Open [localhost:3000](http://localhost:3000). Next.js forwards `/api/*` requests to Spring Boot at `http://localhost:8080` by default.

### Configuration

| Variable | Where to set it | Purpose |
| --- | --- | --- |
| `DATABASE_URL` | Backend environment or root `.env.local` | Pooled PostgreSQL URL. When unset, the local backend reads the bundled CSVs. |
| `DATABASE_URL_UNPOOLED` | Backend environment or root `.env.local` | Direct PostgreSQL URL for the one-time seed. |
| `REVIEW_DB_SEED` | Backend environment | Set to `true` only when importing into empty tables. |
| `GEMINI_API_KEY` | Backend environment or local `backend/.env` | Enables Gemini summaries. |
| `GEMINI_MODEL` | Backend environment or local `backend/.env` | Optional model override. The default is `models/gemini-3.1-flash-lite`. |
| `API_BASE_URL` | Frontend environment | Backend base URL for the Next.js rewrite. |

Keep real credentials in local ignored files or in the hosting provider's environment settings.

## Database and data refresh

Spring Boot loads the `professors` and `reviews` tables into memory at startup. The initial seed reads `backend/data_scraping/professor_data.csv` and `backend/data_scraping/cleaned_reviews.csv`. To seed a new empty database, configure both database URLs, then run `REVIEW_DB_SEED=true mvn spring-boot:run` from `backend/`. The seed refuses to overwrite populated tables. Leave seeding disabled for regular runs.

The Python scrapers write CSVs. A scheduled scrape-to-Neon pipeline is pending.

## Deploy

1. On Render, create a Docker web service from the repository with `backend` as its root directory. Set `DATABASE_URL` and optionally `GEMINI_API_KEY` and `GEMINI_MODEL`. The Docker image expects a populated database. Spring Boot reads Render's `PORT` and defaults to `8080` locally.
2. On Vercel, import the repository with `frontend` as its root directory and use the Next.js defaults. Set `API_BASE_URL` to the Render service's HTTPS base URL without a trailing slash or `/api`.
3. Check that the public frontend's `/api/overview` returns course, professor, and review counts. Then try search and an unseen course/professor pairing in the UI.

## API

| Endpoint | Purpose |
| --- | --- |
| `GET /api/overview` | Dataset counts and top courses and professors |
| `GET /api/search` | General or detailed search using `q`, `course`, `professor`, `difficulty_min`, and `experience_min` |
| `GET /api/courses/{courseCode}` | Course details and instructor comparisons |
| `GET /api/professors/{professorId}` | Professor details and courses taught |
| `GET /api/combinations/summary?course=MAT235&professorId=123` | Gemini summary for an unseen combination when available |
| `GET /api/reviews` | Review data with query and filters |

## Tests and build

Run `mvn test` from `backend/` for the unit tests covering search, unseen combinations, and scoring. They use test fixtures and mocks and require no Neon or Gemini credentials. Run `npm run build` from `frontend/` to build the Next.js app.
