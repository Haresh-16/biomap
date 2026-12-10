# Spend alerts for this deployment. Note: this budget is deleted by `terraform destroy`, so also keep an
# account-wide budget created in the console (see README, "Cost alerts").
resource "aws_budgets_budget" "monthly" {
  name         = "${var.project}-monthly"
  budget_type  = "COST"
  limit_amount = tostring(var.budget_usd)
  limit_unit   = "USD"
  time_unit    = "MONTHLY"

  # By default credits count as negative cost, so a budget stays quiet while free-plan credits drain.
  # Track gross usage instead.
  cost_types {
    include_credit = false
    include_refund = false
  }

  # Actual alerts fire once per month per threshold. Forecast alerts need ~5 weeks of history,
  # so on a new account only the ACTUAL ones work at first.
  dynamic "notification" {
    for_each = [
      { type = "ACTUAL", pct = 50 },
      { type = "ACTUAL", pct = 100 },
      { type = "FORECASTED", pct = 100 },
    ]
    content {
      comparison_operator        = "GREATER_THAN"
      threshold                  = notification.value.pct
      threshold_type             = "PERCENTAGE"
      notification_type          = notification.value.type
      subscriber_email_addresses = [var.alert_email]
    }
  }
}
