# Redis-compatible store shared by every app server (ElastiCache for Valkey): rate limits, one-time
# codes, the daily email count. With a Redis on each server, a code sent by one server would be
# unknown to the other. With two nodes, the second takes over when the first fails.
#
# The password is set once by hand after the first apply (docs/production-high-availability.md), so
# that it is never in Terraform state. The app refuses to start without one.

resource "aws_elasticache_subnet_group" "this" {
  name       = "${var.name}-cache"
  subnet_ids = var.private_subnet_ids
}

resource "aws_security_group" "cache" {
  name        = "${var.name}-cache"
  description = "ApartmentLedger cache - from the app servers only"
  vpc_id      = var.vpc_id
  tags        = { Name = "${var.name}-cache" }
}

resource "aws_vpc_security_group_ingress_rule" "from_app" {
  security_group_id            = aws_security_group.cache.id
  referenced_security_group_id = var.app_security_group_id
  from_port                    = 6379
  to_port                      = 6379
  ip_protocol                  = "tcp"
}

resource "aws_elasticache_replication_group" "this" {
  replication_group_id = "${var.name}-cache"
  description          = "ApartmentLedger rate limits and one-time codes"
  engine               = "valkey"
  engine_version       = "7.2"
  node_type            = var.node_type
  port                 = 6379

  num_cache_clusters         = var.node_count
  automatic_failover_enabled = var.node_count > 1
  multi_az_enabled           = var.node_count > 1

  subnet_group_name          = aws_elasticache_subnet_group.this.name
  security_group_ids         = [aws_security_group.cache.id]
  at_rest_encryption_enabled = true
  transit_encryption_enabled = true
  transit_encryption_mode    = "required"

  snapshot_retention_limit   = 0                     # nothing here outlives a day
  maintenance_window         = "sun:22:30-sun:23:30" # Monday 04:00-05:00 IST
  auto_minor_version_upgrade = true

  lifecycle {
    ignore_changes = [auth_token, auth_token_update_strategy]
  }
}
