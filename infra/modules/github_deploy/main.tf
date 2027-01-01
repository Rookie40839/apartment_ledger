# DP1: the role .github/workflows/deploy.yml assumes with GitHub OIDC (no stored AWS keys).
# It can only upload release bundles and then either run commands on this environment's one server
# (staging), or push the image and roll this environment's Auto Scaling group (production).

data "aws_region" "current" {}
data "aws_caller_identity" "current" {}

resource "aws_iam_openid_connect_provider" "github" {
  count           = var.create_oidc_provider ? 1 : 0
  url             = "https://token.actions.githubusercontent.com"
  client_id_list  = ["sts.amazonaws.com"]
  thumbprint_list = ["6938fd4d98bab03faadb97b34396831e3780aea1", "1c58a3a8518e8759bf075b76b750d4f2df264fcd"]
}

data "aws_iam_openid_connect_provider" "github" {
  count = var.create_oidc_provider ? 0 : 1
  url   = "https://token.actions.githubusercontent.com"
}

locals {
  provider_arn = var.create_oidc_provider ? aws_iam_openid_connect_provider.github[0].arn : data.aws_iam_openid_connect_provider.github[0].arn
}

data "aws_iam_policy_document" "trust" {
  statement {
    actions = ["sts:AssumeRoleWithWebIdentity"]
    principals {
      type        = "Federated"
      identifiers = [local.provider_arn]
    }
    condition {
      test     = "StringEquals"
      variable = "token.actions.githubusercontent.com:aud"
      values   = ["sts.amazonaws.com"]
    }
    # Only jobs that run in this repository's GitHub environment of the same name.
    condition {
      test     = "StringEquals"
      variable = "token.actions.githubusercontent.com:sub"
      values   = ["repo:${var.github_repository}:environment:${var.env}"]
    }
  }
}

resource "aws_iam_role" "deploy" {
  name                 = "${var.name}-github-deploy"
  assume_role_policy   = data.aws_iam_policy_document.trust.json
  max_session_duration = 3600
}

data "aws_iam_policy_document" "deploy" {
  statement {
    sid       = "UploadReleases"
    actions   = ["s3:PutObject"]
    resources = ["${var.bucket_arn}/releases/*"]
  }

  dynamic "statement" {
    for_each = var.single_server ? [1] : []
    content {
      sid     = "RunDeployCommand"
      actions = ["ssm:SendCommand"]
      resources = [
        var.instance_arn,
        "arn:aws:ssm:${data.aws_region.current.name}::document/AWS-RunShellScript",
      ]
    }
  }

  dynamic "statement" {
    for_each = var.single_server ? [1] : []
    content {
      sid       = "ReadCommandResult"
      actions   = ["ssm:GetCommandInvocation", "ssm:ListCommandInvocations"]
      resources = ["*"]
    }
  }

  dynamic "statement" {
    for_each = var.single_server ? [] : [1]
    content {
      sid       = "ReadCurrentRelease"
      actions   = ["s3:GetObject"]
      resources = ["${var.bucket_arn}/releases/current"]
    }
  }

  dynamic "statement" {
    for_each = var.single_server ? [] : [1]
    content {
      sid       = "FindCurrentRelease" # without it a missing file looks like a permission error
      actions   = ["s3:ListBucket"]
      resources = [var.bucket_arn]
      condition {
        test     = "StringLike"
        variable = "s3:prefix"
        values   = ["releases/*"]
      }
    }
  }

  dynamic "statement" {
    for_each = var.single_server ? [] : [1]
    content {
      sid       = "RollServers"
      actions   = ["autoscaling:StartInstanceRefresh", "autoscaling:CancelInstanceRefresh"]
      resources = [var.asg_arn]
    }
  }

  dynamic "statement" {
    for_each = var.single_server ? [] : [1]
    content {
      sid       = "WatchServersAndEcrLogin" # these actions have no resource-level permissions
      actions   = ["autoscaling:DescribeInstanceRefreshes", "autoscaling:DescribeAutoScalingGroups", "ecr:GetAuthorizationToken"]
      resources = ["*"]
    }
  }

  dynamic "statement" {
    for_each = var.single_server ? [] : [1]
    content {
      sid = "PushImage"
      actions = [
        "ecr:BatchCheckLayerAvailability", "ecr:BatchGetImage", "ecr:CompleteLayerUpload", "ecr:GetDownloadUrlForLayer",
        "ecr:InitiateLayerUpload", "ecr:PutImage", "ecr:UploadLayerPart",
      ]
      resources = [var.ecr_repository_arn]
    }
  }
}

resource "aws_iam_role_policy" "deploy" {
  name   = "${var.name}-github-deploy"
  role   = aws_iam_role.deploy.id
  policy = data.aws_iam_policy_document.deploy.json
}
