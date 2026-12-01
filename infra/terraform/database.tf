resource "random_password" "db" {
  length  = 32
  special = false
}

resource "aws_db_subnet_group" "main" {
  name       = var.project
  subnet_ids = data.aws_subnets.default.ids
}

# Free-plan eligible Postgres with PostGIS (CREATE EXTENSION runs in the API's first migration).
resource "aws_db_instance" "main" {
  identifier                 = var.project
  engine                     = "postgres"
  engine_version             = "16"
  instance_class             = "db.t4g.micro"
  allocated_storage          = 20
  storage_type               = "gp2"
  db_name                    = "biomap"
  username                   = "biomap"
  password                   = random_password.db.result
  db_subnet_group_name       = aws_db_subnet_group.main.name
  vpc_security_group_ids     = [aws_security_group.db.id]
  publicly_accessible        = false
  multi_az                   = false
  backup_retention_period    = 1
  auto_minor_version_upgrade = true
  skip_final_snapshot        = true # flip to false (and set final_snapshot_identifier) once you have real data
  deletion_protection        = false
}
