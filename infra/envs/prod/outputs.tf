output "elastic_ip" {
  description = "Point the DNS names at this address."
  value       = module.app_host.public_ip
}

output "instance_id" {
  description = "INSTANCE_ID variable of the GitHub environment."
  value       = module.app_host.instance_id
}

output "bucket_name" {
  description = "AWS_S3_BUCKET parameter, and RELEASE_BUCKET variable of the GitHub environment."
  value       = module.storage.bucket_name
}

output "deploy_role_arn" {
  description = "AWS_DEPLOY_ROLE_ARN variable of the GitHub environment."
  value       = module.github_deploy.role_arn
}

output "ssm_parameter_path" {
  description = "Where start.sh reads the app settings from."
  value       = module.app_host.ssm_path
}

output "ses_dkim_records" {
  value = module.email.dkim_records
}

output "ses_mail_from_records" {
  value = module.email.mail_from_records
}

output "db_endpoint" {
  description = "POSTGRES_HOST parameter."
  value       = module.database.endpoint
}

output "db_master_secret_arn" {
  description = "Only for running deploy/db-roles.sql once."
  value       = module.database.master_user_secret_arn
}
