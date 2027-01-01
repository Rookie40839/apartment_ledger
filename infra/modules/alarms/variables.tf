variable "name" {
  description = "Name prefix, for example al-prod."
  type        = string
}

variable "emails" {
  type = list(string)
}

variable "lb_arn_suffix" {
  type = string
}

variable "target_group_arn_suffix" {
  type = string
}

variable "db_instance_id" {
  type = string
}

variable "server_count" {
  type = number
}
