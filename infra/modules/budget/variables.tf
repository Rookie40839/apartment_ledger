variable "name" {
  description = "Name prefix, for example al-staging."
  type        = string
}

variable "amount_usd" {
  description = "Monthly budget in US dollars (AWS bills in USD)."
  type        = number
}

variable "emails" {
  description = "Addresses that get the budget alerts."
  type        = list(string)
}
