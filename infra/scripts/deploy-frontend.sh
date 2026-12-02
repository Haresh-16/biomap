#!/usr/bin/env bash
# Build the frontend with production settings from Terraform and publish it to S3 + CloudFront.
# Usage: infra/scripts/deploy-frontend.sh   (needs aws cli credentials and terraform state)
set -euo pipefail
source "$(dirname "$0")/_aws-credentials.sh"
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
TF="$ROOT/infra/terraform"

terraform -chdir="$TF" output -raw frontend_env > "$ROOT/frontend/.env.production"
BUCKET="$(terraform -chdir="$TF" output -raw web_bucket)"
DIST="$(terraform -chdir="$TF" output -raw cloudfront_distribution_id)"

cd "$ROOT/frontend"
npm ci
npm run build

# Hashed assets cache forever; index.html must always be revalidated.
aws s3 sync dist/assets "s3://$BUCKET/assets" --delete --cache-control "public,max-age=31536000,immutable"
aws s3 cp dist/index.html "s3://$BUCKET/index.html" --cache-control "no-cache"
aws cloudfront create-invalidation --distribution-id "$DIST" --paths "/index.html" >/dev/null
echo "Deployed: $(terraform -chdir="$TF" output -raw app_url)"
