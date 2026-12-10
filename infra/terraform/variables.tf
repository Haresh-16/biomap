# ---- AWS credentials: prompted for at plan/apply/destroy. Not saved in state or any file.
# Skip the prompts by setting TF_VAR_aws_access_key_id and TF_VAR_aws_secret_access_key in your shell.
# Never put these in terraform.tfvars.
variable "aws_access_key_id" {
  description = "AWS access key ID (starts with AKIA, or ASIA for temporary keys)"
  type        = string
  sensitive   = true
}

variable "aws_secret_access_key" {
  description = "AWS secret access key"
  type        = string
  sensitive   = true
}

variable "aws_session_token" {
  description = "Only for temporary (ASIA...) keys. Leave empty for a normal IAM user key."
  type        = string
  default     = ""
  sensitive   = true
}

variable "project" {
  type    = string
  default = "biomap"
}

variable "region" {
  description = "Mumbai is closest to Chennai; any region with m7i-flex works."
  type        = string
  default     = "ap-south-1"
}

variable "api_image" {
  description = "Container image for the Java API (built by .github/workflows/images.yml)."
  type        = string
}

variable "worker_image" {
  description = "Container image for the Python photogrammetry worker."
  type        = string
}

variable "api_instance_type" {
  description = "Free-plan eligible: t3.micro, t3.small, t4g.micro, t4g.small, c7i-flex.large, m7i-flex.large. t3.small (2 GB) gives the JVM room."
  type        = string
  default     = "t3.small"
}

variable "worker_instance_type" {
  description = "m7i-flex.large = 2 vCPU / 8 GB: the largest free-plan type. ODM needs ~4 GB per 40 images."
  type        = string
  default     = "m7i-flex.large"
}

variable "worker_disk_gb" {
  type    = number
  default = 40
}

variable "worker_idle_minutes" {
  description = "Worker EC2 stops itself after this long with no jobs; the API starts it again on demand."
  type        = number
  default     = 20
}

variable "raw_retention_days" {
  description = "Delete raw drone images this many days after upload (outputs are kept)."
  type        = number
  default     = 30
}

variable "razorpay_key_id" {
  type    = string
  default = ""
}

variable "razorpay_key_secret" {
  type      = string
  default   = ""
  sensitive = true
}

variable "razorpay_webhook_secret" {
  type      = string
  default   = ""
  sensitive = true
}

variable "razorpay_plan_id_pro" {
  type    = string
  default = ""
}

variable "alert_email" {
  description = "Gets an email when monthly spend passes 50% and 100% of budget_usd."
  type        = string
  validation {
    condition     = can(regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$", var.alert_email)) && !endswith(lower(var.alert_email), "@example.com")
    error_message = "Set alert_email in terraform.tfvars to your real address (budget alerts go there)."
  }
}

variable "budget_usd" {
  type    = number
  default = 5
}

variable "extra_callback_urls" {
  description = "Extra Cognito redirect URLs, e.g. for local frontend dev against the real pool."
  type        = list(string)
  default     = ["http://localhost:5173/"]
}
