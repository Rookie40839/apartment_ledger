output "name_servers" {
  description = "Enter these at the domain registrar."
  value       = module.dns.name_servers
}

output "bucket_name" {
  description = "AWS_S3_BUCKET parameter, and RELEASE_BUCKET variable of the GitHub environment."
  value       = module.storage.bucket_name
}

output "asg_name" {
  description = "ASG_NAME variable of the GitHub environment."
  value       = module.app_servers.asg_name
}

output "ecr_repository_url" {
  description = "ECR_REPOSITORY variable of the GitHub environment."
  value       = module.app_servers.ecr_repository_url
}

output "deploy_role_arn" {
  description = "AWS_DEPLOY_ROLE_ARN variable of the GitHub environment."
  value       = module.github_deploy.role_arn
}

output "ssm_parameter_path" {
  description = "Where start.sh reads the app settings from."
  value       = module.app_servers.ssm_path
}

output "db_endpoint" {
  description = "POSTGRES_HOST parameter."
  value       = module.database.endpoint
}

output "db_master_secret_arn" {
  description = "Only for running deploy/db-roles.sql once."
  value       = module.database.master_user_secret_arn
}

output "redis_endpoint" {
  description = "REDIS_HOST parameter (with REDIS_SSL=true)."
  value       = module.cache.primary_endpoint
}

output "redis_group_id" {
  description = "For setting the Redis password once after the first apply."
  value       = module.cache.replication_group_id
}
