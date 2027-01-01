# Emails when something failed, including when it healed by itself: a second failure before anyone
# looks is how a site with a spare goes down. Each address must confirm AWS's subscription email.

resource "aws_sns_topic" "alerts" {
  name = "${var.name}-alerts"
}

resource "aws_sns_topic_subscription" "email" {
  for_each  = toset(var.emails)
  topic_arn = aws_sns_topic.alerts.arn
  protocol  = "email"
  endpoint  = each.value
}

locals {
  lb = { LoadBalancer = var.lb_arn_suffix }
  tg = { LoadBalancer = var.lb_arn_suffix, TargetGroup = var.target_group_arn_suffix }
  db = { DBInstanceIdentifier = var.db_instance_id }

  alarms = {
    server-down = {
      text      = "Fewer healthy app servers than there should be for 5 minutes. A replacement should be starting."
      namespace = "AWS/ApplicationELB", metric = "HealthyHostCount", dims = local.tg
      stat      = "Minimum", op = "LessThanThreshold", threshold = var.server_count, periods = 5, missing = var.server_count > 0 ? "breaching" : "notBreaching"
    }
    server-errors = {
      text      = "More than 10 failed requests (HTTP 5xx from the app) in 5 minutes."
      namespace = "AWS/ApplicationELB", metric = "HTTPCode_Target_5XX_Count", dims = local.lb
      stat      = "Sum", op = "GreaterThanThreshold", threshold = 10, periods = 1, missing = "notBreaching"
    }
    db-cpu = {
      text      = "Database CPU above 80 % for 15 minutes. Consider the next instance size."
      namespace = "AWS/RDS", metric = "CPUUtilization", dims = local.db
      stat      = "Average", op = "GreaterThanThreshold", threshold = 80, periods = 3, missing = "missing"
    }
    db-storage = {
      text      = "Less than 3 GB of database storage free."
      namespace = "AWS/RDS", metric = "FreeStorageSpace", dims = local.db
      stat      = "Minimum", op = "LessThanThreshold", threshold = 3221225472, periods = 1, missing = "missing"
    }
  }
}

resource "aws_cloudwatch_metric_alarm" "this" {
  for_each            = local.alarms
  alarm_name          = "${var.name}-${each.key}"
  alarm_description   = each.value.text
  namespace           = each.value.namespace
  metric_name         = each.value.metric
  dimensions          = each.value.dims
  statistic           = each.value.stat
  comparison_operator = each.value.op
  threshold           = each.value.threshold
  period              = each.key == "server-down" ? 60 : 300
  evaluation_periods  = each.value.periods
  treat_missing_data  = each.value.missing
  alarm_actions       = [aws_sns_topic.alerts.arn]
  ok_actions          = [aws_sns_topic.alerts.arn]
}
