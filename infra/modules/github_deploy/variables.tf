variable "name" {
  description = "Name prefix, for example al-staging."
  type        = string
}

variable "env" {
  description = "staging or prod: the GitHub environment allowed to assume the role."
  type        = string
}

variable "github_repository" {
  description = "Repository part of the OIDC sub claim: owner@owner_id/repo@repo_id (immutable format)"
  type        = string
}

variable "create_oidc_provider" {
  description = "The GitHub OIDC provider exists once per account: create it in one env only."
  type        = bool
  default     = false
}

variable "bucket_arn" {
  type = string
}

variable "instance_arn" {
  type = string
}
