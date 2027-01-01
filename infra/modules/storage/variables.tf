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
  description = "Days to keep deploy bundles under releases/. null keeps them: a server started later than this needs its release."
  type        = number
  default     = 30
}

variable "keep_deleted_files_days" {
  description = "Days a deleted or overwritten file can still be restored. null turns this off."
  type        = number
  default     = null
}
