# Production: survives losing a server, a database machine, a cache node or a whole AWS zone.
#   load balancer (2 zones) -> 2 app servers (Auto Scaling, 2 zones) -> RDS PostgreSQL with a live
#   standby, ElastiCache with a replica, S3.
# Set-up order, costs and failure drills: docs/production-high-availability.md.
# Apply staging first: it creates the account's GitHub OIDC provider, which prod looks up.

locals {
  name = "al-prod"
  env  = "prod"
}

module "network" {
  source     = "../../modules/network"
  name       = local.name
  cidr_block = "10.30.0.0/16"
}

module "dns" {
  source = "../../modules/dns"
  domain = var.domain
}

module "storage" {
  source                  = "../../modules/storage"
  name                    = local.name
  app_origins             = ["https://app.${var.domain}"]
  backup_retention_days   = 30
  release_retention_days  = null # a replacement server downloads the current release, however old
  keep_deleted_files_days = 30
}

module "app_servers" {
  source                    = "../../modules/app_servers"
  name                      = local.name
  env                       = local.env
  vpc_id                    = module.network.vpc_id
  public_subnet_ids         = module.network.public_subnet_ids
  instance_type             = var.instance_type
  server_count              = var.server_count
  replace_unhealthy_servers = var.replace_unhealthy_servers
  certificate_arn           = module.dns.certificate_arn
  bucket_name               = module.storage.bucket_name
  bucket_arn                = module.storage.bucket_arn
}

resource "aws_route53_record" "site" {
  for_each = toset([var.domain, "app.${var.domain}", "api.${var.domain}"])
  zone_id  = module.dns.zone_id
  name     = each.value
  type     = "A"
  alias {
    name                   = module.app_servers.lb_dns_name
    zone_id                = module.app_servers.lb_zone_id
    evaluate_target_health = false
  }
}

module "database" {
  source                = "../../modules/database"
  name                  = local.name
  vpc_id                = module.network.vpc_id
  private_subnet_ids    = module.network.private_subnet_ids
  app_security_group_id = module.app_servers.security_group_id
  instance_class        = var.db_instance_class
  multi_az              = var.db_standby
}

module "cache" {
  source                = "../../modules/cache"
  name                  = local.name
  vpc_id                = module.network.vpc_id
  private_subnet_ids    = module.network.private_subnet_ids
  app_security_group_id = module.app_servers.security_group_id
  node_count            = var.cache_node_count
}

module "alarms" {
  source                  = "../../modules/alarms"
  name                    = local.name
  emails                  = var.budget_emails
  lb_arn_suffix           = module.app_servers.lb_arn_suffix
  target_group_arn_suffix = module.app_servers.target_group_arn_suffix
  db_instance_id          = module.database.instance_id
  server_count            = var.server_count
}

module "budget" {
  source     = "../../modules/budget"
  name       = local.name
  amount_usd = var.budget_amount_usd
  emails     = var.budget_emails
}

module "github_deploy" {
  source               = "../../modules/github_deploy"
  name                 = local.name
  env                  = local.env
  github_repository    = var.github_repository
  create_oidc_provider = false
  bucket_arn           = module.storage.bucket_arn
  single_server        = false
  asg_arn              = module.app_servers.asg_arn
  ecr_repository_arn   = module.app_servers.ecr_repository_arn
}
