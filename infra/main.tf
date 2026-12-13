# Design contract only. No provider, backend, credentials, data sources or resources.
terraform {
  required_version = ">= 1.6.0, < 2.0.0"
}
variable "additional_budget_cad" {
  type    = number
  default = 0
  validation {
    condition     = var.additional_budget_cad == 0
    error_message = "Paid infrastructure is outside this review."
  }
}
locals {
  staging = {
    network = {
      cidr        = "10.70.0.0/16"
      zones       = 2
      app_private = ["10.70.1.0/24", "10.70.2.0/24"]
      db_private  = ["10.70.3.0/24", "10.70.4.0/24"]
      ingress     = ["approved-vpn -> internal-lb:443", "internal-lb -> app:8080", "app -> db:5432", "migration-job -> db:5432"]
    }
    compute       = { replicas = 2, public_ip = false, max_pool_each = 8, read_only = true }
    load_balancer = { internal = true, tls_min = "1.2", health = "/actuator/health", affinity = true }
    postgres      = { major = 17, public = false, encrypted = true, require_tls = true, backup_days = 7, point_in_time = true }
    secrets       = ["runtime", "migration", "backup", "reconciliation"]
    observability = { private = true, retention_days = 7, traces = false }
    tags          = { Project = "Sendly", Environment = "simulation", Lifecycle = "ephemeral", Owner = "portfolio" }
  }
}
output "proposal" {
  value = local.staging
  precondition {
    condition     = !local.staging.postgres.public && !local.staging.compute.public_ip && local.staging.load_balancer.internal
    error_message = "Only isolated staging may be proposed."
  }
}
