variable "name" {
  description = "Name prefix, for example al-prod."
  type        = string
}

variable "vpc_id" {
  type = string
}

variable "private_subnet_ids" {
  type = list(string)
}

variable "app_security_group_id" {
  description = "Only this security group may connect."
  type        = string
}

variable "node_type" {
  type    = string
  default = "cache.t4g.micro"
}

variable "node_count" {
  description = "2 fails over by itself. 1 is cheaper: sign-in codes stop working while AWS replaces a failed node."
  type        = number
  default     = 2
}
