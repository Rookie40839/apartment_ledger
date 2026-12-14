variable "name" {
  description = "Name prefix, for example al-staging."
  type        = string
}

variable "env" {
  description = "staging or prod. Also the SSM path the server may read: /apartmentledger/<env>/."
  type        = string
  validation {
    condition     = contains(["staging", "prod"], var.env)
    error_message = "env must be staging or prod."
  }
}

variable "vpc_id" {
  type = string
}

variable "subnet_id" {
  description = "A public subnet."
  type        = string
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

variable "bucket_arn" {
  description = "The app's S3 bucket (storage module)."
  type        = string
}

variable "ses_identity_arns" {
  description = "SES identities the app may send as (email module)."
  type        = list(string)
  default     = []
}

variable "compose_version" {
  description = "Docker Compose plugin release."
  type        = string
  default     = "v5.8.1"
}

variable "compose_sha256_aarch64" {
  description = "SHA-256 of docker-compose-linux-aarch64 for that release (from its checksums.txt)."
  type        = string
  default     = "e169103deb35aa6633a78eca0a2a0658275d573dd689a33c839c71badfa00cce"
}
