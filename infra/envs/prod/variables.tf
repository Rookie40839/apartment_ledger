variable "domain" {
  description = "The real domain, for example example.in. Sites: <domain>, app.<domain>, api.<domain>."
  type        = string
}

variable "instance_type" {
  type    = string
  default = "t4g.small"
}

variable "db_instance_class" {
  type    = string
  default = "db.t4g.micro"
}

variable "server_count" {
  description = "App servers kept running: 2 (survives losing one without downtime) or 1 (cheaper, minutes of downtime). 0 before the first deploy."
  type        = number
  default     = 2
}

variable "replace_unhealthy_servers" {
  description = "false during first set-up, so that servers are not replaced while the database is still empty."
  type        = bool
  default     = true
}

variable "db_standby" {
  description = "Live database standby in a second zone, with automatic failover."
  type        = bool
  default     = true
}

variable "cache_node_count" {
  type    = number
  default = 2
}

variable "budget_amount_usd" {
  description = "Monthly budget for the alert, in USD."
  type        = number
}

variable "budget_emails" {
  type = list(string)
}

variable "github_repository" {
  # GitHub OIDC subject format for repositories created after 15 Jul 2026 (this one was created
  # 18 Aug 2026): owner@owner_id/repo@repo_id. The IDs never change, so a deleted and re-created
  # repository with the same name cannot assume the role.
  # https://github.blog/changelog/2026-04-23-immutable-subject-claims-for-github-actions-oidc-tokens
  description = "owner@owner_id/repo@repo_id allowed to deploy, as it appears in the OIDC sub claim."
  type        = string
  default     = "Rookie40839@183851111/apartment_ledger@1338513627"
}
