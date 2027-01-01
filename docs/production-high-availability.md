# Production that survives failures

Nothing here has been applied. Each `terraform apply` is the owner's, run by hand.

```
visitor -> load balancer (2 zones) -> app server A (zone a)  -> PostgreSQL primary (zone a) ==copied live==> standby (zone b)
                                   -> app server B (zone b)  -> Redis primary               ==copied live==> replica
                                                             -> S3 (files, with restore of deleted ones)
```

| What fails | What happens | Downtime |
|---|---|---|
| One app server | The load balancer stops using it after about 30 s; the other carries on and a new one is started | Some failed requests in those 30 s |
| The database machine or its zone | The standby, which has every committed change, takes over | 60 to 120 s typical ([AWS](https://docs.aws.amazon.com/AmazonRDS/latest/UserGuide/Concepts.MultiAZ.Failover.html)) |
| A Redis node | The replica takes over. Codes sent in the last moments may be lost; people ask for a new one | Slow sign-in until it has |
| A whole AWS zone | All of the above at once | The database's 60 to 120 s |
| Bad data (a wrong delete, a bad release) | Mirroring copies mistakes too. Restore the automatic backup to any minute in the last 35 days into a new database | Manual |
| GitHub | Running servers do not need it, and replacements start from S3 and ECR | None |
| The whole Mumbai region, or the AWS account | **Not covered** | Until it returns |

Not covered on purpose: a second region. Notifications queued in memory on a server that dies are lost, and a scheduled job that was running when its server died runs again at its next time, not at once.

## What had to change in the app
- **Redis is shared**, so a code sent by one server works on the other. Scheduled jobs already run on one server only (ShedLock), files are already in S3, and sign-in keeps nothing on the server.
- **Redis failover.** When the Redis machine vanished, the app kept waiting on the dead connection: every login took 10 s and was still stuck after 3 minutes. It now checks the connection before use (`RedisConfig`) and was normal again in about 30 s in the same drill.
- **Database failover.** A query in flight on a dead database stops after 60 s (`socketTimeout`) instead of hanging.
- **The load balancer's check** is `/actuator/health/traffic`, which leaves out the database and Redis. With readiness, a database failover would make every server look broken and get them all replaced.
- **Visitors' addresses.** `Caddyfile.lb` takes them from the load balancer. Otherwise all visitors share one rate limit.
- **Stopping a server** finishes queued emails first.

## Rule for database migrations
During a deploy, old and new servers run together for some minutes. A migration must keep the running release working: add columns and tables in one release, and remove or rename old ones in a later release.

## Set-up, in order
Needs: the AWS account on the **paid plan** (a free-plan account closes by itself when its credits or 6 months end), a real domain, and staging applied first.

1. **Apply with no servers.** In `infra/envs/prod`, copy the two example files and fill them in. Leave `server_count = 0` and `replace_unhealthy_servers = false`. Then:
   ```
   terraform init "-backend-config=backend.hcl"
   terraform apply "-target=module.dns.aws_route53_zone.this"
   terraform output name_servers
   ```
   Enter those name servers at the domain registrar. If the domain already has DNS records (email, a name pointing at staging), create them in this zone first. Then run `terraform apply`. It waits until the certificate is issued.
2. **Set the Redis password.** 16 to 128 letters and digits, the same value as the `REDIS_PASSWORD` parameter in step 3. Run it twice, first with `ROTATE`, then with `SET`, waiting for the group to be `available` in between:
   ```
   aws elasticache modify-replication-group --replication-group-id al-prod-cache --auth-token "<password>" --auth-token-update-strategy ROTATE --apply-immediately
   ```
3. **SSM parameters** under `/apartmentledger/prod/`, as in `docs/deployment.md` section 1, with `POSTGRES_HOST` = `db_endpoint`, `POSTGRES_PORT` = `5432`, `SPRING_FLYWAY_URL` = `jdbc:postgresql://<db_endpoint>:5432/apartmentledger?sslmode=require`, `REDIS_HOST` = `redis_endpoint`, `REDIS_PORT` = `6379`, `REDIS_SSL` = `true`. `ACME_EMAIL` is not needed.
4. **GitHub environment `prod`** variables: `AWS_DEPLOY_ROLE_ARN`, `ASG_NAME`, `ECR_REPOSITORY`, `RELEASE_BUCKET`, `API_HOST`, and the `VITE_FIREBASE_*` ones. Do not set `INSTANCE_ID`.
5. **Run the deploy workflow** for prod. With no servers it only uploads the release.
6. **Start one server and create the database roles.** Set `server_count = 1`, apply, and open a Session Manager session on it. Run `sudo dnf -y install postgresql16`, then `deploy/db-roles.sql` from `/opt/apartmentledger/current` as its header describes, with user `al_master` and the password from `db_master_secret_arn` (RDS console). The app retries by itself and starts.
7. **Go to two.** Set `server_count = 2` and `replace_unhealthy_servers = true`, and apply. Confirm the alert emails' subscription.
8. **Brevo:** turn off IP blocking for API keys (Settings > Security > Authorized IPs). Servers get new addresses when they are replaced, and Brevo turns blocking on by itself after 30 days without a new address, so emails would stop the next time a server is replaced ([Brevo](https://help.brevo.com/hc/en-us/articles/5740111683858)).

## Drills before the first paying society
1. Terminate one app server in the EC2 console. The site must keep working, and a second server must be back in about 10 minutes.
2. RDS console > Reboot > **with failover**. Sign-in must work again within about 2 minutes.
3. ElastiCache console > **Failover primary**. Ask for a sign-in code afterwards.
4. Restore the database to a point in time as a new instance, check a society's ledger in it, then delete it. A backup nobody has restored is not known to work.

## If a city ever outgrows one database
Every table carries `society_id` and every request is tied to one society, so a society can move to another database later. Until the largest database size is in sight, a bigger instance is a setting (`db_instance_class`) and a few minutes of failover.
