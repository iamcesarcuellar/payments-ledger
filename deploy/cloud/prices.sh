#!/bin/sh
# The first half of make cloud-prices (docs/operations/cloud-cost.md, ADR 254): the prices AWS publishes for everyone,
# which ask for no account. Each service's list for the region goes into the build folder (target/cloud/prices, about
# 300 MB in all); one downloaded in the last day is not downloaded again. The second half, deploy/cloud/prices.mjs, takes
# from them the few that are used.
set -eu
cd "$(dirname "$0")/../.."

lists=target/cloud/prices
region=us-east-2
address=https://pricing.us-east-1.amazonaws.com/offers/v1.0/aws
services="AmazonEC2 AmazonEKS AmazonRDS AmazonMSK AWSELB AmazonVPC AmazonCloudWatch AWSSecretsManager awskms AmazonECR AmazonS3 AWSDataTransfer"

mkdir -p "$lists"
for service in $services; do
  if [ -n "$(find "$lists" -name "$service.csv" -mtime -1)" ]; then
    echo "  $service: downloaded in the last day"
    continue
  fi
  curl --fail --silent --show-error --proto '=https' --tlsv1.2 --output "$lists/$service.csv.part" \
    "$address/$service/current/$region/index.csv"
  mv "$lists/$service.csv.part" "$lists/$service.csv"
  echo "  $service: downloaded ($(($(wc -c < "$lists/$service.csv") / 1000)) kB)"
done
