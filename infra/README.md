# Infrastructure (Terraform)

Nothing here has been applied. Every `terraform apply` waits for the owner's yes (DP2 for staging, DP3 for production).

```
infra/
  bootstrap/        once per account, local state: the S3 bucket for Terraform state
  modules/
    network/        VPC, 2 public + 2 private subnets, internet gateway, no NAT gateway
    app_host/       EC2 t4g (Graviton, AL2023), Elastic IP, security group 80/443, instance role
    storage/        S3 bucket: private, SSE-S3, CORS for presigned PUT, lifecycle
    app_servers/    load balancer, Auto Scaling group, ECR repository (production)
    database/       RDS PostgreSQL 16 with a standby (production)
    cache/          ElastiCache for Valkey, Redis-compatible (production)
    dns/            Route 53 zone and ACM certificate (production)
    alarms/         failure alerts by email (production)
    budget/         monthly AWS Budgets alert by email
    github_deploy/  GitHub OIDC role for .github/workflows/deploy.yml
  envs/
    staging/        one server (app_host); Postgres and Redis run in containers on it
    prod/           app_servers, database, cache, dns and alarms instead of app_host
```

## Use

```sh
# Once: state bucket (local state; keep bootstrap/terraform.tfstate safe, or import it later)
cd infra/bootstrap && terraform init && terraform apply

# Each environment
cd infra/envs/staging
cp backend.hcl.example backend.hcl            # put the state bucket name in
cp terraform.tfvars.example terraform.tfvars  # fill in
terraform init -backend-config=backend.hcl
terraform plan                                # DP2: shown to the owner before any apply
```

Apply staging before prod: staging creates the account's GitHub OIDC provider, and prod looks it up.

For production follow docs/production-high-availability.md. For staging, after apply, copy the outputs into the GitHub environment of the same name (Settings > Environments): `AWS_DEPLOY_ROLE_ARN`, `INSTANCE_ID`, `RELEASE_BUCKET`, `API_HOST`. Then create the SSM parameters under `/apartmentledger/<env>/` (docs/deployment.md section 2).

## What each environment creates, and what it costs

All prices are on-demand, region `ap-south-1` (Mumbai), in USD, from AWS's own price data:
the AWS Price List API files `https://pricing.us-east-1.amazonaws.com/offers/v1.0/aws/<service>/current/ap-south-1/index.json`
(publication dates below), and for the EC2 instance hour the same data the EC2 pricing page uses
(`b0.p.awsstatic.com/pricing/2.0/meteredUnitMaps/ec2/.../Asia Pacific (Mumbai)/Linux`, published 2026-12-11).
Read on 15 Dec 2026. "Per month" is 730 hours. Taxes (GST) and free-tier credits are not included;
check the AWS Pricing Calculator before applying.

### Staging

| Resource (Terraform) | Size | Unit price (source, publication date) | Per month |
|---|---|---|---|
| EC2 instance `aws_instance.app` | t4g.small, Linux, on demand | $0.0112 per hour (EC2 pricing data, 2026-12-11) | $8.18 |
| EBS root volume | 20 GB gp3 | $0.0912 per GB-month (AmazonEC2, 2026-12-11) | $1.82 |
| Elastic IP `aws_eip.app` (public IPv4, in use) | 1 | $0.005 per hour (AmazonVPC, 2026-12-14) | $3.65 |
| CloudWatch agent metrics (memory, disk) | 2 custom metrics | $0.30 per metric-month, first 10,000 (AmazonCloudWatch, 2026-12-11) | $0.60 |
| S3 bucket `aws_s3_bucket.this` | by use | $0.025 per GB-month (first 50 TB); $0.005 per 1,000 PUT/LIST; $0.004 per 10,000 GET (AmazonS3, 2026-12-14) | by use |
| Data out to the internet | by use | $0.1093 per GB beyond the global free tier, first 10 TB (AWSDataTransfer, 2026-12-10) | by use |
| SSM parameters `/apartmentledger/staging/*` | Standard tier | The price list charges only Advanced parameters ($0.05 per parameter-month) and higher-throughput API calls (AWSSystemsManager, 2026-12-10); Standard parameters are not listed | $0 |
| KMS key `alias/aws/ssm` (decrypting SecureStrings) | AWS managed | The $1 per key-month charge is for customer managed keys (awskms, 2026-12-10); request charges apply | about $0 |
| AWS Budgets `aws_budgets_budget.monthly` | 1 budget, no actions | $0.00 per budget-day (AWSBudgets `BudgetsUsage`, 2026-09-11) | $0 |
| VPC, subnets, route table, internet gateway, security groups, IAM roles and policies, instance profile, GitHub OIDC provider | n/a | No line item in the price lists (AmazonVPC lists IPv4, NAT gateways and endpoints; none are created here) | $0 |
| **Fixed total** | | | **about $14.25 + usage** |

### Production

Survives losing a server, a database machine, a Redis node or a zone ([how](../docs/production-high-availability.md)).
Prices read on 1 Jan 2027 from the same price lists.

| Resource (Terraform) | Size | Unit price (source, publication date) | Per month |
|---|---|---|---|
| App servers (Auto Scaling group) | 2 x t4g.small | $0.0112 per hour (AmazonEC2, 2026-12-29) | $16.35 |
| EBS root volumes | 2 x 20 GB gp3 | $0.0912 per GB-month (AmazonEC2, 2026-12-29) | $3.65 |
| Public IPv4 addresses | 2 servers + 2 load balancer | $0.005 per hour (AmazonVPC, 2026-12-14) | $14.60 |
| Application Load Balancer | 1 | $0.0239 per hour, plus $0.008 per LCU-hour (AWSELB, 2026-12-10) | $17.45 + up to $5.84 per LCU |
| RDS PostgreSQL, Multi-AZ | db.t4g.micro | $0.042 per hour (AmazonRDS, 2026-12-18) | $30.66 |
| RDS storage, Multi-AZ | 20 GB gp3 | $0.262 per GB-month (AmazonRDS, 2026-12-18) | $5.24 |
| ElastiCache for Valkey | 2 x cache.t4g.micro | $0.016 per hour (AmazonElastiCache, 2026-12-24) | $23.36 |
| Secrets Manager (RDS master password) | 1 | $0.40 per secret-month | $0.40 |
| Route 53 hosted zone | 1 | $0.50 per zone-month (AmazonRoute53, 2026-12-10) | $0.50 |
| CloudWatch alarms and metrics | 4 alarms, up to 6 custom metrics | $0.10 and $0.30 each (AmazonCloudWatch, 2026-12-17) | $2.20 |
| ECR, S3, backups beyond the database size, data out | by use | $0.10, $0.025, $0.095 and $0.1093 per GB | by use |
| **Fixed total** | | | **about $114.40 + usage** |

Cheaper settings in `terraform.tfvars`, and what each gives up:

| Setting | Saves | Gives up |
|---|---|---|
| `server_count = 1` | $13.65 | A dead server means about 5 to 10 minutes of downtime while it is replaced |
| `cache_node_count = 1` | $11.68 | Sign-in codes stop while AWS replaces a failed Redis node; password sign-in still works |
| `db_standby = false` | $17.95 | A dead database machine means a restore from backup by hand. Not recommended |

Email is not an AWS cost: it goes through Brevo (free plan: 300 emails a day, with a "Sent with Brevo" footer; paid plans by volume). The SES identities DP1 planned were removed in L3; if they were ever applied, the next `terraform plan` destroys them, which is expected. Brevo setup: `docs/deployment.md` section 1b.

Not created by DP1 and priced when added: AWS Backup for the 90-day RDS snapshots (DP3), RDS storage autoscaling beyond 20 GB.
