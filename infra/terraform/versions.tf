terraform {
  required_version = ">= 1.7" # for the removed block in network.tf
  required_providers {
    aws    = { source = "hashicorp/aws", version = "~> 6.0" }
    random = { source = "hashicorp/random", version = "~> 3.6" }
  }
}

# Credentials are asked for on every run (no defaults below), so Terraform never falls back to
# your AWS CLI profile. Explicit keys take precedence over every other credential source.
provider "aws" {
  region     = var.region
  access_key = var.aws_access_key_id
  secret_key = var.aws_secret_access_key
  token      = var.aws_session_token == "" ? null : var.aws_session_token
  default_tags {
    tags = { Project = var.project, ManagedBy = "terraform" }
  }
}
