variable "name" {
  description = "Name prefix, for example al-prod."
  type        = string
}

variable "env" {
  description = "The SSM path the servers may read: /apartmentledger/<env>/."
  type        = string
}

variable "vpc_id" {
  type = string
}

variable "public_subnet_ids" {
  description = "Public subnets in at least two zones (a load balancer needs two)."
  type        = list(string)
}

variable "instance_type" {
  description = "Graviton type with at least 2 GB of memory."
  type        = string
  default     = "t4g.small"
}

variable "root_volume_gb" {
  type    = number
  default = 20
}

variable "server_count" {
  description = "Servers kept running. 2 survives losing one without downtime; 1 means a few minutes of downtime while it is replaced."
  type        = number
  default     = 2
}

variable "replace_unhealthy_servers" {
  description = "Replace a server when its app stops answering. Turn off during first set-up, or to investigate a server."
  type        = bool
  default     = true
}

variable "certificate_arn" {
  description = "Validated ACM certificate for the three site names."
  type        = string
}

variable "bucket_name" {
  type = string
}

variable "bucket_arn" {
  type = string
}
