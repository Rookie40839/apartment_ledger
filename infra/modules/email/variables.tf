variable "domain" {
  description = "Domain to send from (for example example.in). Empty to skip the domain identity."
  type        = string
  default     = ""
}

variable "mail_from_subdomain" {
  description = "Custom MAIL FROM subdomain, for example \"mail\" for mail.example.in. Empty to skip."
  type        = string
  default     = ""
}

variable "email_addresses" {
  description = "Single addresses to verify (SES emails each one a link)."
  type        = list(string)
  default     = []
}
