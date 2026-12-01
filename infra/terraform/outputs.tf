output "app_url" {
  value = local.app_url
}

output "web_bucket" {
  value = aws_s3_bucket.web.bucket
}

output "cloudfront_distribution_id" {
  value = aws_cloudfront_distribution.web.id
}

output "data_bucket" {
  value = aws_s3_bucket.data.bucket
}

output "razorpay_webhook_url" {
  value = "${local.app_url}api/billing/webhook/razorpay"
}

output "api_instance_id" {
  value = aws_instance.api.id
}

output "worker_instance_id" {
  value = aws_instance.worker.id
}

# Paste into frontend/.env.production before `npm run build`.
output "frontend_env" {
  value = <<-EOT
    VITE_AUTH_MODE=cognito
    VITE_COGNITO_DOMAIN=${local.cognito_domain}
    VITE_COGNITO_CLIENT_ID=${aws_cognito_user_pool_client.web.id}
    VITE_REDIRECT_URI=${local.app_url}
  EOT
}
