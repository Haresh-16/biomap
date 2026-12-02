# Sourced by the other scripts: ask for AWS keys for this run only (never saved to disk).
# Already exported AWS_ACCESS_KEY_ID / AWS_SECRET_ACCESS_KEY (or TF_VAR_ equivalents) are reused.
if [[ -z "${AWS_ACCESS_KEY_ID:-}" ]]; then
  AWS_ACCESS_KEY_ID="${TF_VAR_aws_access_key_id:-}"
  AWS_SECRET_ACCESS_KEY="${TF_VAR_aws_secret_access_key:-}"
  AWS_SESSION_TOKEN="${TF_VAR_aws_session_token:-}"
fi
if [[ -z "${AWS_ACCESS_KEY_ID:-}" ]]; then
  read -r -p "AWS access key ID: " AWS_ACCESS_KEY_ID
  read -r -s -p "AWS secret access key: " AWS_SECRET_ACCESS_KEY; echo
  read -r -s -p "AWS session token (Enter if none): " AWS_SESSION_TOKEN; echo
fi
export AWS_ACCESS_KEY_ID AWS_SECRET_ACCESS_KEY
if [[ -n "${AWS_SESSION_TOKEN:-}" ]]; then export AWS_SESSION_TOKEN; else unset AWS_SESSION_TOKEN; fi
unset AWS_PROFILE
