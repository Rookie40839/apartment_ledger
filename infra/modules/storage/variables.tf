variable "name" {
  description = "Name prefix, for example al-staging."
  type        = string
}

variable "app_origins" {
  description = "Origins allowed to PUT presigned uploads, for example [\"https://app.example.in\"]."
  type        = list(string)
}

variable "backup_retention_days" {
  description = "Days to keep objects under backups/."
  type        = number
  default     = 30
}

variable "release_retention_days" {
  description = "Days to keep deploy bundles under releases/."
  type        = number
  default     = 30
}
