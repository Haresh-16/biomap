# BioMap

Drone imagery to biodiversity data. Upload a flight's photos, get a georeferenced orthomosaic and a textured 3D model (OpenDroneMap), then mark species, nests and habitat on them. Repeat surveys of the same site build a count-over-time series.

```
frontend/   Vite + vanilla JS, OpenLayers (2D), three.js (3D), Cognito PKCE, Razorpay checkout
api/        Java 21 / Spring Boot 3.5: auth, projects + roles, surveys, annotations (PostGIS), paywall
worker/     Python 3.12: SQS job -> NodeODM (pyodm) -> Cloud Optimized GeoTIFF + GLB -> S3
infra/      docker-compose for local, Terraform for AWS free tier, deploy scripts
```

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the design and the reasoning behind each choice.

## Features

- **Photogrammetry:** images go browser -> S3 directly (presigned URLs), then a queued job runs OpenDroneMap. Quality presets (fast / standard / high) and an optional textured 3D model.
- **2D annotation:** the orthomosaic streams from S3 as a COG (no tile server). Draw points, lines and areas, each with a species/class label, count, confidence and notes. Edit, move and delete. Export GeoJSON for QGIS or GBIF pipelines.
- **3D annotation:** click on the textured mesh to place labelled markers.
- **Monitoring:** per-project "species over time" table, summing counts per label across surveys.
- **AuthN:** Cognito Hosted UI, email sign-up and verification, authorization code + PKCE. The API validates Cognito access tokens (signature, issuer, client_id, token_use).
- **AuthZ:** per-project roles. OWNER manages members and deletion, EDITOR uploads, processes and annotates (and edits their own annotations), VIEWER reads and exports. Non-members get 404.
- **Paywall:** FREE and PRO plans enforced server-side (projects, processing jobs per month, images per survey, 3D models, collaborators). Razorpay Subscriptions with signed checkout verification and idempotent, signature-checked webhooks. A project's limits follow its owner's plan.

## Run locally

Needs Docker (give it 8 GB RAM for NodeODM), Node 22.

```bash
docker compose up --build            # Postgres+PostGIS, MinIO (S3), ElasticMQ (SQS), NodeODM, API, worker
cd frontend && npm install && npm run dev
```

Open http://localhost:5173 and sign in with any email (dev mode mints local tokens; billing "checkout" succeeds instantly). Create a project, a survey, upload 20 to 40 overlapping geotagged photos and press **Process**. Sample datasets: https://github.com/OpenDroneMap/odm_data (for example `odm_data_aukerman`, take a subset of images).

MinIO console: http://localhost:9001 (biomap / biomap-secret). NodeODM: http://localhost:3000.

Tests:

```bash
cd api && mvn verify
cd worker && pip install -r requirements-dev.txt && pytest -q
cd frontend && npm run build
```

## Deploy to AWS

1. **Push to GitHub.** `.github/workflows/ci.yml` tests everything and publishes `ghcr.io/<you>/biomap-api` and `biomap-worker`. In GitHub > Packages, set both packages to public (or add registry credentials to the instances).
2. **Razorpay (optional at first).** In test mode, create a monthly Plan and note its id, and your key id and secret.
3. **Terraform.**
   ```bash
   cd infra/terraform
   cp terraform.tfvars.example terraform.tfvars   # fill in email, image names, Razorpay values
   terraform init
   terraform apply                                # asks for an AWS access key ID and secret
   ```
   Terraform asks for AWS keys on every run and ignores your AWS CLI profile. Use an IAM user's access key (IAM > Users > Security credentials > Create access key). To skip the prompts for one shell session, set `TF_VAR_aws_access_key_id` and `TF_VAR_aws_secret_access_key`. The scripts in `infra/scripts` ask the same way.
4. **Frontend.** `infra/scripts/deploy-frontend.sh` (bash) or `deploy-frontend.ps1` (Windows PowerShell) builds with the Cognito settings from Terraform and publishes to S3 + CloudFront. On Windows: `powershell -ExecutionPolicy Bypass -File infra\scripts\deploy-frontend.ps1`
5. **Webhook.** In Razorpay, add a webhook to the `razorpay_webhook_url` output for `subscription.activated`, `subscription.charged`, `subscription.cancelled`, `subscription.halted`, `subscription.completed`, using the same secret as `razorpay_webhook_secret`.
6. Open the `app_url` output.

New images: push to `main`, then `infra/scripts/restart-services.sh api` (or `restart-services.ps1 api` on Windows) (the worker pulls the latest image every time it starts).

## What runs where, and what it costs

| Piece | AWS service | Notes |
|---|---|---|
| Frontend + HTTPS for the API | S3 + CloudFront | one domain, `/api/*` routed to the API |
| Sign-in | Cognito | free up to 10,000 monthly active users |
| API | EC2 t3.small (2 GB) + Elastic IP | always on |
| Database | RDS PostgreSQL db.t4g.micro, 20 GB | PostGIS enabled by the first migration |
| Jobs | SQS + dead-letter queue | |
| Photogrammetry | EC2 m7i-flex.large (8 GB) + 8 GB swap | **started by the API when a job is queued, stops itself after 20 idle minutes** |
| Files | S3 | raw images expire after 30 days, outputs are kept |
| Guard rail | AWS Budgets | emails you at 80% forecast / 100% actual of `budget_usd` |

AWS accounts created on or after 15 July 2025 get the Free plan: credits (USD 100, plus up to 100 more) for 6 months, and every instance type above is free-plan eligible. Within that, the API box and database run continuously, while the 8 GB worker only bills for the hours it is actually processing. Older accounts on the classic 12-month tier get t3.micro and db.t4g.micro hours free; set `api_instance_type = "t3.micro"` there and expect the worker hours to be billed. Check current prices for your region before going live.

**Capacity on free tier:** OpenDroneMap needs roughly 4 GB RAM for 40 images and 16 GB for 250. With 8 GB plus swap, plan caps are 40 images (FREE) and 100 (PRO). To go bigger, raise `worker_instance_type` and the caps in `api/.../billing/Plan.java`, or point `NODEODM_URL` at a larger NodeODM-compatible node.

## Cost alerts

Terraform creates a `biomap-monthly` budget that emails `alert_email` at 50% and 100% of `budget_usd`, counting usage before credits. `terraform destroy` deletes it, so also keep an account-wide budget made in the console (Billing and Cost Management > Budgets > Create budget > Monthly cost budget, with credits excluded). AWS refreshes budget data up to three times a day, so alerts can arrive hours after the threshold is crossed. They come from AWS Budgets and need no confirmation; check spam the first time.

## Configuration

API environment variables are listed in `api/src/main/resources/application.yml`; in AWS they live in SSM Parameter Store under `/biomap/api/` (secrets as SecureString) and are loaded each time the service starts. The worker reads `/biomap/worker/`.
