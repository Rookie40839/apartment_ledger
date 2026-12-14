data "aws_region" "current" {}

output "identity_arns" {
  description = "Every identity the app may send as (for the instance role)."
  value = concat(
    aws_sesv2_email_identity.domain[*].arn,
    [for a in aws_sesv2_email_identity.address : a.arn],
  )
}

output "dkim_records" {
  description = "CNAME records to add at the registrar for Easy DKIM."
  value = var.domain == "" ? [] : [
    for t in aws_sesv2_email_identity.domain[0].dkim_signing_attributes[0].tokens : {
      type  = "CNAME"
      name  = "${t}._domainkey.${var.domain}"
      value = "${t}.dkim.amazonses.com"
    }
  ]
}

output "mail_from_records" {
  description = "MX and SPF records for the custom MAIL FROM domain."
  value = var.domain != "" && var.mail_from_subdomain != "" ? [
    { type = "MX", name = "${var.mail_from_subdomain}.${var.domain}", value = "10 feedback-smtp.${data.aws_region.current.name}.amazonses.com" },
    { type = "TXT", name = "${var.mail_from_subdomain}.${var.domain}", value = "\"v=spf1 include:amazonses.com ~all\"" },
  ] : []
}
