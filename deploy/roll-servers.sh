#!/usr/bin/env bash
# Production deploy, run by .github/workflows/deploy.yml after the release is in S3 and the image in
# ECR. Points releases/current at the new release, then replaces the servers: new ones start first,
# and an old one stops only when its replacement is healthy. If that fails, the pointer goes back,
# so a server started later gets the release that works.
#
# Needs BUCKET, ASG, ECR and GITHUB_SHA. POLL_SECONDS is for the test.
set -euo pipefail
POINTER="s3://${BUCKET}/releases/current"
POLL_SECONDS="${POLL_SECONDS:-15}"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

if out="$(aws s3 cp "$POINTER" "$work/previous" 2>&1)"; then
  echo "previous release: $(head -1 "$work/previous")"
elif grep -q '(404)' <<<"$out"; then
  echo "no previous release: this is the first deploy"
else
  echo "could not read $POINTER: $out" >&2
  exit 1
fi

printf '%s\n%s\n' "$GITHUB_SHA" "${ECR}:${GITHUB_SHA}" > "$work/current"
aws s3 cp "$work/current" "$POINTER" --only-show-errors

restore() {
  if [ -s "$work/previous" ]; then
    aws s3 cp "$work/previous" "$POINTER" --only-show-errors
    echo "releases/current is back on $(head -1 "$work/previous")" >&2
  fi
}

servers="$(aws autoscaling describe-auto-scaling-groups --auto-scaling-group-names "$ASG" \
  --query 'AutoScalingGroups[0].DesiredCapacity' --output text)" || { restore; exit 1; }
if [ "$servers" = "0" ]; then
  echo "::notice::Release uploaded. No servers are running yet: set server_count in terraform.tfvars and apply."
  echo "NO_SERVERS=1" >> "${GITHUB_ENV:-/dev/null}"
  exit 0
fi

id="$(aws autoscaling start-instance-refresh --auto-scaling-group-name "$ASG" \
  --preferences '{"MinHealthyPercentage":100,"MaxHealthyPercentage":200,"InstanceWarmup":60,"SkipMatching":false}' \
  --query InstanceRefreshId --output text)" || { restore; exit 1; }
echo "instance refresh $id for $servers server(s)"

status=Pending
for _ in $(seq 1 120); do # 30 minutes
  read -r status percent < <(aws autoscaling describe-instance-refreshes --auto-scaling-group-name "$ASG" \
    --instance-refresh-ids "$id" --query 'InstanceRefreshes[0].[Status,PercentageComplete]' --output text || echo "Unknown 0")
  echo "$status $percent%"
  case "$status" in
    Successful) exit 0 ;;
    Failed|Cancelled|RollbackFailed|RollbackSuccessful) break ;;
  esac
  sleep "$POLL_SECONDS"
done

echo "the new servers did not become healthy (last status: $status)" >&2
restore
aws autoscaling cancel-instance-refresh --auto-scaling-group-name "$ASG" >/dev/null 2>&1 || true
exit 1
