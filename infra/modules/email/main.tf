# DP1: SES sender identities. A domain identity with Easy DKIM (its three CNAME records are an
# output, for the registrar) and/or single verified addresses (staging, before the domain exists).
# New accounts start in the SES sandbox; production access is requested by hand (DP3).

resource "aws_sesv2_email_identity" "domain" {
  count          = var.domain == "" ? 0 : 1
  email_identity = var.domain
  dkim_signing_attributes {
    next_signing_key_length = "RSA_2048_BIT"
  }
}

resource "aws_sesv2_email_identity_mail_from_attributes" "domain" {
  count                  = var.domain != "" && var.mail_from_subdomain != "" ? 1 : 0
  email_identity         = aws_sesv2_email_identity.domain[0].email_identity
  mail_from_domain       = "${var.mail_from_subdomain}.${var.domain}"
  behavior_on_mx_failure = "USE_DEFAULT_VALUE"
}

resource "aws_sesv2_email_identity" "address" {
  for_each       = toset(var.email_addresses)
  email_identity = each.value
}
