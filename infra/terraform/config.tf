# Runtime configuration lives in SSM Parameter Store (free standard tier), not in EC2 user data,
# so secrets aren't visible in the instance metadata. Parameter name = environment variable name.
resource "random_password" "internal_token" {
  length  = 40
  special = false
}

locals {
  cognito_domain = "https://${aws_cognito_user_pool_domain.main.domain}.auth.${var.region}.amazoncognito.com"

  api_env = {
    DB_URL                  = "jdbc:postgresql://${aws_db_instance.main.endpoint}/biomap"
    DB_USER                 = aws_db_instance.main.username
    AWS_REGION              = var.region
    DATA_BUCKET             = aws_s3_bucket.data.bucket
    JOB_QUEUE_URL           = aws_sqs_queue.jobs.url
    WORKER_INSTANCE_ID      = aws_instance.worker.id
    CORS_ORIGINS            = trimsuffix(local.app_url, "/")
    AUTH_MODE               = "cognito"
    COGNITO_ISSUER_URI      = "https://cognito-idp.${var.region}.amazonaws.com/${aws_cognito_user_pool.main.id}"
    COGNITO_CLIENT_ID       = aws_cognito_user_pool_client.web.id
    COGNITO_USERINFO_URI    = "${local.cognito_domain}/oauth2/userInfo"
    BILLING_PROVIDER        = "razorpay"
    RAZORPAY_KEY_ID         = var.razorpay_key_id
    RAZORPAY_PLAN_ID_PRO    = var.razorpay_plan_id_pro
  }

  api_secrets = {
    DB_PASSWORD             = random_password.db.result
    INTERNAL_TOKEN          = random_password.internal_token.result
    RAZORPAY_KEY_SECRET     = var.razorpay_key_secret
    RAZORPAY_WEBHOOK_SECRET = var.razorpay_webhook_secret
  }

  worker_env = {
    AWS_REGION    = var.region
    JOB_QUEUE_URL = aws_sqs_queue.jobs.url
    API_URL       = "http://${aws_instance.api.private_ip}:8080"
    NODEODM_URL   = "http://nodeodm:3000"
  }
}

resource "aws_ssm_parameter" "api" {
  for_each = local.api_env
  name     = "/${var.project}/api/${each.key}"
  type     = "String"
  value    = each.value == "" ? " " : each.value # SSM rejects empty strings
}

resource "aws_ssm_parameter" "api_secret" {
  for_each = nonsensitive(toset(keys(local.api_secrets)))
  name     = "/${var.project}/api/${each.key}"
  type     = "SecureString"
  value    = local.api_secrets[each.key] == "" ? " " : local.api_secrets[each.key]
}

resource "aws_ssm_parameter" "worker" {
  for_each = local.worker_env
  name     = "/${var.project}/worker/${each.key}"
  type     = "String"
  value    = each.value
}

resource "aws_ssm_parameter" "worker_token" {
  name  = "/${var.project}/worker/INTERNAL_TOKEN"
  type  = "SecureString"
  value = random_password.internal_token.result
}
