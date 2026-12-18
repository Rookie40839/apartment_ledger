variable "app_host" {
  description = "Host name of the staging web app, for example app.al-staging.duckdns.org (S3 CORS)."
  type        = string
}

variable "instance_type" {
  type    = string
  default = "t4g.small"
}

variable "budget_amount_usd" {
  description = "Monthly budget for the alert, in USD."
  type        = number
}

variable "budget_emails" {
  type = list(string)
}

variable "github_repository" {
  description = "owner/repo allowed to deploy."
  type        = string
  default     = "Rookie40839/apartment_ledger"
}
