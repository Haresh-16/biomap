# Architecture

```mermaid
flowchart LR
  B[Browser<br/>OpenLayers + three.js] -->|HTTPS| CF[CloudFront]
  CF -->|/ static| WEB[(S3 web bucket)]
  CF -->|/api/*| API[Java API<br/>EC2 t3.small]
  B -->|sign-in, PKCE| COG[Cognito Hosted UI]
  B -->|presigned PUT images<br/>presigned GET COG/GLB, HTTP range| DATA[(S3 data bucket)]
  API --> RDS[(RDS Postgres + PostGIS)]
  API -->|job message| SQS[[SQS jobs]]
  API -->|StartInstances| WK
  subgraph WK[Worker EC2 m7i-flex.large, stops when idle]
    PY[Python worker] -->|pyodm| ODM[NodeODM / ODM]
  end
  SQS --> PY
  PY <-->|raw in, COG + GLB out| DATA
  PY -->|status callbacks| API
  RZP[Razorpay] -->|signed webhooks| CF
```

## Request flows

**Upload and process**
1. `POST /api/surveys/{id}/upload-urls` checks role (EDITOR) and the plan's image cap, returns presigned S3 PUT URLs. The browser uploads directly to `raw/{project}/{survey}/images/`; the API never handles image bytes.
2. `POST /api/surveys/{id}/process` counts what is in S3, checks the monthly job quota and 3D entitlement, marks the survey QUEUED, sends one SQS message and starts the worker instance.
3. The worker downloads the images, creates a NodeODM task with options built from the survey's quality preset, and reports progress to `/api/internal/...` (shared token, blocked at CloudFront, reachable only inside the VPC).
4. On completion it converts the orthophoto to a Web-Mercator, tile-aligned COG, uploads it and the GLB to `processed/{project}/{survey}/`, and reports COMPLETED with the keys and WGS84 bounds.

**View and annotate**
- `GET /api/surveys/{id}` returns short-lived presigned GET URLs. OpenLayers reads the COG straight from S3 with range requests, so there is no tile server to run or pay for.
- Annotations are GeoJSON in EPSG:4326. A DB trigger derives a PostGIS geometry (GIST-indexed) for bbox queries. 3D markers are stored in the mesh's local coordinates.

## Decisions

**Python for photogrammetry: kept.** ODM is itself Python, `pyodm` is the official NodeODM client, and the format conversion (GDAL via rasterio, rio-cogeo) is Python-native. The heavy compute happens inside NodeODM (C++), so the orchestrator's language has no performance impact. It runs as a queue consumer rather than a web service: nothing needs to call it synchronously, and SQS gives retries, a dead-letter queue and scale-to-zero for free.

**Java for everything else, as one service.** Auth, projects, surveys, annotations and billing are separate packages with clear boundaries (each owns its tables and exposes a service), but they deploy as a single Spring Boot app. On a 2 GB instance, four JVMs would not fit, and splitting later is mechanical because the packages only talk through services.

**COG instead of a tile server.** A tile server (TiTiler, GeoServer) is another always-on process. Cloud Optimized GeoTIFFs in Web-Mercator, read by OpenLayers over HTTP range requests, give smooth zooming with nothing running.

**Scale-to-zero worker.** The 8 GB processing box is the most expensive piece. The API starts it when it queues a job; a systemd timer on the box stops it after 20 minutes with no work and an empty queue. Queued messages wait up to 4 days.

**One job at a time per worker.** ODM uses all available RAM. Two jobs on 8 GB would both fail, so scaling is by adding worker instances.

**Razorpay over Stripe.** Stripe is invite-only for Indian businesses. Razorpay Subscriptions are reached over plain REST (no SDK). `PaymentProvider` keeps the gateway swappable.

**Paywall enforcement is server-side only.** `EntitlementService` is the single place limits are checked; the frontend only reacts to HTTP 402 with an upgrade prompt. Cancelled subscriptions keep PRO until the paid period ends; webhooks are deduplicated by event id.

**Secrets in SSM Parameter Store**, not in EC2 user data, and instances use IAM roles (no access keys) and Session Manager (no SSH, no open port 22).

## Security notes

- The API port accepts traffic only from CloudFront's origin-facing IP list and the worker's security group.
- CloudFront reaches the API over plain HTTP to the instance's public address (viewers always get HTTPS). For end-to-end TLS, put a certificate on the instance (for example Caddy with a domain) and switch the origin to HTTPS.
- The data bucket is private with all public access blocked; presigned URLs expire after 60 minutes.
- Dev auth (`AUTH_MODE=dev`) refuses to start unless the `dev` Spring profile is active.
- Worker job messages are checked so a job can only read and write its own survey's prefixes.

## Extending

- **ML detection:** add a second worker step that runs a detector (for example a YOLO model for birds or trees) on the orthophoto tiles and writes annotations with `properties.source = "model"` and a confidence; reviewers confirm or delete them in the existing UI.
- **Bigger datasets:** point `NODEODM_URL` at ClusterODM or a larger instance; raise the plan caps.
- **Stripe:** implement `PaymentProvider` and select it with `BILLING_PROVIDER=stripe`.
