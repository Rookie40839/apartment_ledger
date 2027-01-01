variable "name" {
  description = "Name prefix, for example al-prod."
  type        = string
}

variable "vpc_id" {
  type = string
}

variable "private_subnet_ids" {
  description = "At least two private subnets in different zones."
  type        = list(string)
}

variable "app_security_group_id" {
  description = "Only this security group may connect."
  type        = string
}

variable "engine_version" {
  type    = string
  default = "16"
}

variable "instance_class" {
  type    = string
  default = "db.t4g.micro"
}

variable "allocated_storage_gb" {
  type    = number
  default = 20
}

variable "max_allocated_storage_gb" {
  description = "Storage autoscaling ceiling."
  type        = number
  default     = 50
}

variable "multi_az" {
  description = "Keep a synchronous standby in a second zone and fail over to it automatically. Doubles the database price."
  type        = bool
  default     = true
}

variable "backup_retention_days" {
  description = "Days of automatic backups, restorable to any minute (RDS allows up to 35)."
  type        = number
  default     = 35
}
