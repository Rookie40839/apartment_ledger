output "instance_id" {
  value = aws_instance.app.id
}

output "instance_arn" {
  value = aws_instance.app.arn
}

output "public_ip" {
  description = "Elastic IP: point the DNS names here."
  value       = aws_eip.app.public_ip
}

output "security_group_id" {
  value = aws_security_group.app.id
}

output "role_name" {
  value = aws_iam_role.app.name
}

output "ssm_path" {
  value = local.ssm_path
}
