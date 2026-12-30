# Deployment – Vercel (frontend) + Render (backend) + Neon (database)

Owner: Ahmed. Everything below is done once; after that every merge into `main` deploys automatically.

```
 Browser ──HTTPS──> Vercel (React build)  ──/api rewrite──>  Render (Spring Boot, Docker)  ──JDBC/SSL──>  Neon (PostgreSQL)
```

## 1. Backend on Render

1. https://render.com → sign in with GitHub → **New → Blueprint** → choose the repository.
   Render reads `render.yaml` and creates the web service `resort-clinic-backend` (Docker, folder `backend`).
2. Fill in the environment variables (ask Hagar for the Neon values in a **private** message):

   | Variable | Example |
   |---|---|
   | `DB_URL` | `jdbc:postgresql://<neon-host>/clinic?sslmode=require` |
   | `DB_USERNAME` | `<neon user>` |
   | `DB_PASSWORD` | `<neon password>` |
   | `JWT_SECRET` | a random text of **at least 32 characters** (not the one from `.env`) |
   | `CORS_ORIGINS` | the Vercel address from step 2, e.g. `https://resort-clinic.vercel.app` |

3. First deploy: **Manual Deploy → Deploy latest commit**. Flyway creates all tables.
4. Check: `https://<render-name>.onrender.com/api/health` → `{"status":"UP","database":"UP"}`.
5. **Settings → Deploy Hook** → copy the URL → GitHub repo → Settings → Secrets and variables → Actions →
   New secret `RENDER_DEPLOY_HOOK_URL`.

> The free Render plan sleeps after 15 minutes without requests; the first request then takes ~1 minute.
> Open `/api/health` a minute before the demo.

## 2. Frontend on Vercel

1. https://vercel.com → **Add New → Project** → import the repository (framework: Create React App).
   `vercel.json` already sets the build command, the `build` folder and the rewrite that makes page refreshes work.
2. Nothing to set for the backend address: the build command in `vercel.json` sets `REACT_APP_API_URL` to the website's
   own address, and the `/api` rewrite passes the calls on to Render. (Some networks cannot reach Render directly.) This
   wins over a `REACT_APP_API_URL` in the Vercel settings. If the website's address changes, change it in `vercel.json`.
3. Deploy. Copy the Vercel address into Render's `CORS_ORIGINS` (step 1.2) and redeploy the backend.
4. For deploys from GitHub Actions (optional – Vercel's own Git integration also deploys `main`):
   create a token (Account → Tokens) and add the secrets `VERCEL_TOKEN`, `VERCEL_ORG_ID`, `VERCEL_PROJECT_ID`
   (the two ids are in `.vercel/project.json` after running `npx vercel link` once locally).

## 3. How the pipeline works

| Workflow | When | What |
|---|---|---|
| `.github/workflows/ci.yml` | every pull request to `main` + every merge | frontend tests + build, backend `mvn test`, backend image is built and started |
| `.github/workflows/deploy.yml` | after CI succeeded on `main`, or "Run workflow" | Render deploy hook + Vercel production deploy |

A pull request can only be merged when the required CI jobs are green
(repo → Settings → Branches → rule for `main` → *Require status checks*: `Frontend – tests + build`, `Backend – mvn test`).

## 4. Run the backend in Docker locally (optional)

```bash
docker build -t resort-clinic-backend backend
docker run -p 8080:8080 --env-file backend/.env resort-clinic-backend
```

## 5. Live addresses (since 22 December 2026)

| | URL |
|---|---|
| Frontend (Vercel) | https://resort-clinic-system.vercel.app |
| Backend (Render) | https://resort-clinic-backend.onrender.com/api/health |

## Optional settings (Dec 2026)
| Variable | What it does |
|---|---|
| `APP_TIME_ZONE` | The resort's clock (default `Africa/Cairo`). Render's servers run on UTC; without this, visit times, "today" and which booking slots are already over were 2–3 hours off. The Dockerfile also sets `TZ=Africa/Cairo`. |
| `BREVO_API_KEY` | E-mails with verification codes (forgotten room password, new or forgotten PIN). Free Brevo account, 300 e-mails a day. |
| `MAIL_FROM` | The sender address, verified in Brevo. |
| `APP_URL` | The sign-in link written in the e-mails (default the Vercel address). |
| `DRUG_CATALOG_LIVE` | `false` turns off the live medicine search in RxNav (default `true`). |
| `DRUG_LABELS_LIVE` | `false` turns off the live product labels from openFDA (default `true`; free, no key, only the active ingredient is sent). |
| `DSS_TRIAL_MODE` | `true` shows the decision-support rules that no physician has approved yet, labelled, for a trial with made-up patients (default `false`). Remove it before real patients. |
| `APP_MEDICAL_UPDATES_LIVE` | `false` stops loading new headlines (default `true`). |

## Brevo: allow the server to send e-mails (one time)

Render's free servers change their internet address (IP). Brevo can block addresses it does not know: it then e-mails the
account owner about an unknown IP and **does not send the code**. Nobody has to approve single users. Change one setting:

1. Sign in at https://app.brevo.com with the account that owns the API key.
2. Open **Settings → Security → Authorized IPs**.
3. **Deactivate blocking** for API keys. Approving one single address is not enough, because it changes.
4. Test "Forgot password?" on the site. If it still fails, the page says that the e-mail could not be sent, and the Render log shows the answer of Brevo.

The API key alone now protects the account, so keep it only in Render's environment variables. More: [Brevo help](https://help.brevo.com/hc/en-us/articles/5740111683858), [Brevo developers](https://developers.brevo.com/docs/ip-security).

## Services without a key (26 December 2026)

RxNav, WHO, ECDC, EMA, FDA, PubMed, OpenStreetMap and Nominatim need no account and no key. The backend must be able to reach
the internet by HTTPS. OpenStreetMap and Nominatim are called by the visitor's browser and are meant for low traffic; read
their [tile policy](https://operations.osmfoundation.org/policies/tiles/) before heavy use.

## Before the first start of this version on the shared database

The migrations V38–V44, V950 and V952 move the hotel's data into the schema `hotel` and remove the old table
`guest_stays` after copying it.

1. Make a Neon **branch** or backup of the database first. The step back is that copy.
2. Stop older versions of the backend: they cannot work with the new tables.
3. Start the new backend. Flyway runs the migrations by itself.
4. Compare the number of patients, visits, prescriptions and stays with the numbers from before.

This was rehearsed on a local PostgreSQL 17 copy built from `main` with demo data; the counts were identical.

## The first sign-in is slow: the free server sleeps

Render's free server stops when nobody has used it for a while and starts again at the next visit. On 2026-12-26 that first
answer took more than a minute; afterwards answers took 0.3–0.4 seconds.

- The sign-in page wakes the server as soon as it opens, says that it is starting, and signs in by itself when it is ready.
- No request waits longer than two minutes; then the button opens again with a message.
- The image starts faster (unpacked jar, light compiler, class archive): 17.4 s before, 8.6 s after on a developer's laptop
  limited to one processor. Render's free processor is slower, so expect more there.
- Before a demonstration, open the sign-in page two or three minutes early. Only a paid server never sleeps.

## Invented history on the demonstration site

The live server loads only `db/migration`. To show three months of clinic work there (invented people, no emergencies):

1. Make a Neon branch as a backup.
2. On Render set `FLYWAY_LOCATIONS` to `classpath:db/migration,classpath:db/live-history` and deploy.

It runs once and only adds rows. **Never** name `db/demo` on the live server: V906 deletes the records that are there.
Leave `db/live-history` out for a clinic with real patients.
