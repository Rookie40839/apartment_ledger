# DP1: staging. One Graviton server running Caddy, the backend, Redis and Postgres (the
# staging-db Compose profile). No RDS, no NAT gateway.

locals {
  name = "al-staging"
  env  = "staging"
}

module "network" {
  source     = "../../modules/network"
  name       = local.name
  cidr_block = "10.20.0.0/16"
}

module "storage" {
  source                = "../../modules/storage"
  name                  = local.name
  app_origins           = ["https://${var.app_host}"]
  backup_retention_days = 14
}

module "email" {
  source              = "../../modules/email"
  domain              = var.ses_domain
  mail_from_subdomain = ""
  email_addresses     = var.ses_sender_addresses
}

module "app_host" {
  source            = "../../modules/app_host"
  name              = local.name
  env               = local.env
  vpc_id            = module.network.vpc_id
  subnet_id         = module.network.public_subnet_ids[0]
  instance_type     = var.instance_type
  bucket_arn        = module.storage.bucket_arn
  ses_identity_arns = module.email.identity_arns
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
  create_oidc_provider = true
  bucket_arn           = module.storage.bucket_arn
  instance_arn         = module.app_host.instance_arn
}
