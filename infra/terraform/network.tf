# Default VPC keeps this free: no NAT gateway (~$32/month) is needed because instances have public IPs.
data "aws_vpc" "default" {
  default = true
}

data "aws_subnets" "default" {
  filter {
    name   = "vpc-id"
    values = [data.aws_vpc.default.id]
  }
}

data "aws_ec2_managed_prefix_list" "cloudfront" {
  name = "com.amazonaws.global.cloudfront.origin-facing"
}

resource "aws_security_group" "api" {
  name        = "${var.project}-api"
  description = "API: reachable only from CloudFront and the worker"
  vpc_id      = data.aws_vpc.default.id

  ingress {
    description     = "CloudFront origin fetches"
    from_port       = 8080
    to_port         = 8080
    protocol        = "tcp"
    prefix_list_ids = [data.aws_ec2_managed_prefix_list.cloudfront.id]
  }

  # All rules live inline here. Never add aws_vpc_security_group_ingress_rule for this group:
  # inline rules are authoritative and Terraform would delete the separate one on the next apply.
  ingress {
    description     = "Worker status callbacks"
    from_port       = 8080
    to_port         = 8080
    protocol        = "tcp"
    security_groups = [aws_security_group.worker.id]
  }

  egress {
    from_port   = 0
    to_port     = 0
    protocol    = "-1"
    cidr_blocks = ["0.0.0.0/0"]
  }
}

resource "aws_security_group" "worker" {
  name        = "${var.project}-worker"
  description = "Photogrammetry worker: no inbound access"
  vpc_id      = data.aws_vpc.default.id

  egress {
    from_port   = 0
    to_port     = 0
    protocol    = "-1"
    cidr_blocks = ["0.0.0.0/0"]
  }
}

# This rule used to be a separate aws_vpc_security_group_ingress_rule. Mixed with the group's inline
# rules, each apply deleted it again. It is now inline in aws_security_group.api; this block drops the
# old resource from state without touching AWS, so no duplicate or revoke happens.
removed {
  from = aws_vpc_security_group_ingress_rule.api_from_worker
  lifecycle {
    destroy = false
  }
}

resource "aws_security_group" "db" {
  name        = "${var.project}-db"
  description = "Postgres: API only"
  vpc_id      = data.aws_vpc.default.id

  ingress {
    from_port       = 5432
    to_port         = 5432
    protocol        = "tcp"
    security_groups = [aws_security_group.api.id]
  }
}
