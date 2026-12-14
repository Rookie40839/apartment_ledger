# DP1: production. The same server shape as staging, with PostgreSQL on RDS in private subnets.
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

module "storage" {
  source                = "../../modules/storage"
  name                  = local.name
  app_origins           = ["https://app.${var.domain}"]
  backup_retention_days = 30
}

module "email" {
  source              = "../../modules/email"
  domain              = var.domain
  mail_from_subdomain = "mail"
  email_addresses     = []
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

module "database" {
  source                = "../../modules/database"
  name                  = local.name
  vpc_id                = module.network.vpc_id
  private_subnet_ids    = module.network.private_subnet_ids
  app_security_group_id = module.app_host.security_group_id
  instance_class        = var.db_instance_class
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
  instance_arn         = module.app_host.instance_arn
}
