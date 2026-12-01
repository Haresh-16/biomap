data "aws_ssm_parameter" "al2023" {
  name = "/aws/service/ami-amazon-linux-latest/al2023-ami-kernel-default-x86_64"
}

# ---- API: always on (t3.small, 2 GB)
resource "aws_instance" "api" {
  ami                         = data.aws_ssm_parameter.al2023.value
  instance_type               = var.api_instance_type
  subnet_id                   = data.aws_subnets.default.ids[0]
  vpc_security_group_ids      = [aws_security_group.api.id]
  iam_instance_profile        = aws_iam_instance_profile.api.name
  associate_public_ip_address = true
  user_data_replace_on_change = true
  user_data = templatefile("${path.module}/templates/api-userdata.sh.tftpl", {
    project = var.project
    region  = var.region
    image   = var.api_image
  })

  metadata_options {
    http_tokens = "required" # IMDSv2 only
  }

  root_block_device {
    volume_size = 12
    volume_type = "gp3"
    encrypted   = true
  }

  tags = { Name = "${var.project}-api", Role = "${var.project}-api" }

  lifecycle {
    ignore_changes = [ami] # don't rebuild the box every time Amazon publishes a new AMI
  }
}

# Stable DNS name for the CloudFront origin.
resource "aws_eip" "api" {
  instance = aws_instance.api.id
  domain   = "vpc"
  tags     = { Name = "${var.project}-api" }
}

# ---- Worker: NodeODM + Python worker. Off unless jobs are waiting (stops itself when idle).
resource "aws_instance" "worker" {
  ami                                  = data.aws_ssm_parameter.al2023.value
  instance_type                        = var.worker_instance_type
  subnet_id                            = data.aws_subnets.default.ids[0]
  vpc_security_group_ids               = [aws_security_group.worker.id]
  iam_instance_profile                 = aws_iam_instance_profile.worker.name
  associate_public_ip_address          = true
  instance_initiated_shutdown_behavior = "stop" # `shutdown -h` from the idle timer = stop, not terminate
  user_data_replace_on_change          = true
  user_data = templatefile("${path.module}/templates/worker-userdata.sh.tftpl", {
    project      = var.project
    region       = var.region
    image        = var.worker_image
    idle_minutes = var.worker_idle_minutes
    queue_url    = aws_sqs_queue.jobs.url
  })

  metadata_options {
    http_tokens = "required"
  }

  root_block_device {
    volume_size = var.worker_disk_gb
    volume_type = "gp3"
    encrypted   = true
  }

  tags = { Name = "${var.project}-worker", Role = "${var.project}-worker" }

  lifecycle {
    ignore_changes = [ami]
  }
}
