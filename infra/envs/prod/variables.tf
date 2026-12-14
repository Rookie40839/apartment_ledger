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
