#!/usr/bin/env bash
# Pull the latest images and restart containers via SSM Run Command (no SSH needed).
# Usage: infra/scripts/restart-services.sh [api|worker|all]
set -euo pipefail
source "$(dirname "$0")/_aws-credentials.sh"
TF="$(cd "$(dirname "$0")/../terraform" && pwd)"
target="${1:-all}"
run() {
  aws ssm send-command --instance-ids "$1" --document-name AWS-RunShellScript \
    --parameters "commands=[\"systemctl restart $2\"]" --query Command.CommandId --output text
}
if [[ "$target" == api || "$target" == all ]]; then run "$(terraform -chdir="$TF" output -raw api_instance_id)" biomap-api; fi
if [[ "$target" == worker || "$target" == all ]]; then
  echo "Worker restarts on its next start (it stops itself when idle). If it is running:"
  run "$(terraform -chdir="$TF" output -raw worker_instance_id)" biomap-worker || true
fi
