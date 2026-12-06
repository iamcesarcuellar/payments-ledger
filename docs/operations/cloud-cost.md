# What the cloud would cost

An estimate of what the [cloud environment](cloud.md) would cost in AWS, in US dollars, at the prices AWS publishes for
everyone. It is not a quotation, and nobody has been billed: the environment has never been applied. It includes neither
taxes nor discounts, and rests on what is [assumed](#what-is-assumed) of its use.

<!-- cost-summary:start -->
| Size | A month | A day | Of the month, by use |
| --- | ---: | ---: | ---: |
| Small | $375.16 | $12.33 | $16.03 |
| Production | $1,298.14 | $42.68 | $81.58 |
<!-- cost-summary:end -->

The small size is for a demonstration, and a day is what it would cost to keep it on for twenty-four hours; the time it
takes to create and to delete, which nobody has measured, is on top. The last column is the part of the month that
depends on how much the environment is used; the rest is what its machines and its disks cost while they are there, used
or not.

## How it is calculated

`make cloud-cost` calculates it and writes this document's tables, in some seconds, with no account and no network
([ADR 254](../adr/0254-the-cost-from-the-plan-and-public-prices.md)):

- **What there is** comes from Terraform: the plan of each size, with the simulated provider of its
  [tests](cloud.md#what-is-checked). [deploy/cloud/pieces.mjs](../../deploy/cloud/pieces.mjs) says what AWS charges for
  each type of resource; one it does not know is an error, and so nobody adds a resource without saying what it costs.
- **The prices** come from [the lists](#the-prices) AWS publishes for the region, which ask for no account. The
  repository keeps only the ones that are used, in [deploy/cloud/prices.json](../../deploy/cloud/prices.json), each with
  the number of its row (its SKU), the day it took effect and the address of its list. `make cloud-prices` takes them
  again; the lists, about 300 MB, stay in the build folder.
- **How much it is used** is assumed, in [deploy/cloud/assumptions.json](../../deploy/cloud/assumptions.json).

Anyone can repeat it by hand: each row below is an amount by a price. `make lint` repeats it at every change, fails when
this document says something else, and warns when the prices are more than 180 days old.

## The small size

<!-- cost-small:start -->
| What | How much a month | Price of each | A month |
| --- | ---: | ---: | ---: |
| **Nodes** |  |  | **127.17** |
| 2 machines `t3.large` | 1,460 hours | 0.0832 | 121.47 |
| Their disks, of 20 GB | 40 GB a month | 0.08 | 3.20 |
| Their processors, above their share | 50 processor-hours | 0.05 | 2.50 |
| **Kubernetes** |  |  | **73.00** |
| The control plane | 730 hours | 0.10 | 73.00 |
| **Kafka** |  |  | **68.58** |
| 2 brokers `kafka.t3.small` | 1,460 hours | 0.0456 | 66.58 |
| Their disks, of 10 GB | 20 GB a month | 0.10 | 2.00 |
| **Way out** |  |  | **36.95** |
| 1 NAT gateway | 730 hours | 0.045 | 32.85 |
| A public address for each | 730 hours | 0.005 | 3.65 |
| What goes through | 10 GB | 0.045 | 0.45 |
| **PostgreSQL** |  |  | **25.66** |
| `db.t4g.small`, in one zone | 730 hours | 0.032 | 23.36 |
| Its disk | 20 GB a month | 0.115 | 2.30 |
| **Way in** |  |  | **24.16** |
| The load balancer | 730 hours | 0.0225 | 16.43 |
| A public address in each zone | 1,460 hours | 0.005 | 7.30 |
| What it carries | 73 unit-hours | 0.006 | 0.44 |
| **Logs** |  |  | **9.89** |
| The control plane's | 15 GB | 0.50 | 7.50 |
| The network's connections | 5 GB | 0.25 | 1.25 |
| The database's | 1 GB | 0.50 | 0.50 |
| Kafka's | 1 GB | 0.50 | 0.50 |
| Kept 7 days | 3.9 GB a month | 0.03 | 0.12 |
| The connections, kept 7 days | 1.2 GB a month | 0.023 | 0.03 |
| **Keys and secrets** |  |  | **7.35** |
| Secrets | 10 secrets | 0.40 | 4.00 |
| Keys | 3 keys | 1.00 | 3.00 |
| What is asked of them | 100,000 requests | 0.03 for 10,000 | 0.30 |
| How often they are read | 10,000 requests | 0.05 for 10,000 | 0.05 |
| **Traffic** |  |  | **1.90** |
| Between zones, out of one and into the other | 100 GB | 0.01 | 1.00 |
| To the internet | 10 GB | 0.09 | 0.90 |
| **Images** |  |  | **0.50** |
| What the registry keeps | 5 GB a month | 0.10 | 0.50 |
| **All of it** |  |  | **375.16** |
<!-- cost-small:end -->

## The production size

<!-- cost-production:start -->
| What | How much a month | Price of each | A month |
| --- | ---: | ---: | ---: |
| **Kafka** |  |  | **476.76** |
| 3 brokers `kafka.m7g.large` | 2,190 hours | 0.204 | 446.76 |
| Their disks, of 100 GB | 300 GB a month | 0.10 | 30.00 |
| **PostgreSQL** |  |  | **299.68** |
| `db.m9g.large`, in two zones | 730 hours | 0.366 | 267.18 |
| Its disk, in each zone | 100 GB a month | 0.23 | 23.00 |
| Its copies, beyond the disk's size | 100 GB a month | 0.095 | 9.50 |
| **Nodes** |  |  | **232.75** |
| 3 machines `m7i.large` | 2,190 hours | 0.1008 | 220.75 |
| Their disks, of 50 GB | 150 GB a month | 0.08 | 12.00 |
| **Way out** |  |  | **111.75** |
| 3 NAT gateways | 2,190 hours | 0.045 | 98.55 |
| A public address for each | 2,190 hours | 0.005 | 10.95 |
| What goes through | 50 GB | 0.045 | 2.25 |
| **Kubernetes** |  |  | **73.00** |
| The control plane | 730 hours | 0.10 | 73.00 |
| **Logs** |  |  | **42.40** |
| The control plane's | 30 GB | 0.50 | 15.00 |
| The network's connections | 50 GB | 0.25 | 12.50 |
| The database's | 10 GB | 0.50 | 5.00 |
| Kept 90 days | 133 GB a month | 0.03 | 3.99 |
| The connections, kept 90 days | 148 GB a month | 0.023 | 3.40 |
| Kafka's | 5 GB | 0.50 | 2.50 |
| **Way in** |  |  | **31.76** |
| The load balancer | 730 hours | 0.0225 | 16.43 |
| A public address in each zone | 2,190 hours | 0.005 | 10.95 |
| What it carries | 730 unit-hours | 0.006 | 4.38 |
| **Traffic** |  |  | **19.00** |
| Between zones, out of one and into the other | 1,000 GB | 0.01 | 10.00 |
| To the internet | 100 GB | 0.09 | 9.00 |
| **Keys and secrets** |  |  | **10.05** |
| Secrets | 10 secrets | 0.40 | 4.00 |
| Keys | 3 keys | 1.00 | 3.00 |
| What is asked of them | 1,000,000 requests | 0.03 for 10,000 | 3.00 |
| How often they are read | 10,000 requests | 0.05 for 10,000 | 0.05 |
| **Images** |  |  | **1.00** |
| What the registry keeps | 10 GB a month | 0.10 | 1.00 |
| **All of it** |  |  | **1,298.14** |
<!-- cost-production:end -->

## What weighs most

The three pieces that weigh most in each size, and what would make each one cheaper, at what price in other things. A
commitment to AWS of one or three years would lower every machine's, and is not counted: it is a discount.

<!-- cost-heaviest:start -->
| Size | Piece | A month | Of the whole | What would make it cheaper |
| --- | --- | ---: | ---: | --- |
| Small | Nodes | $127.17 | 34 % | Three machines `t3.medium` in place of two `t3.large`: $30.37 less, with 12 GB of memory in all and not 16, which two versions at once would almost fill. |
| Small | Kubernetes | $73.00 | 19 % | Nothing but turning it off: the control plane has one price, whatever its size. |
| Small | Kafka | $68.58 | 18 % | A Kafka in the cluster, as on the laptop: almost all of it less, with one copy of each event and nobody at AWS to look after it. |
| Production | Kafka | $476.76 | 37 % | The small size's brokers, `kafka.t3.small`: $346.90 less, with a processor that is shared and 300 partitions in each and not 1,000. |
| Production | PostgreSQL | $299.68 | 23 % | One zone in place of two: $133.59 less, and half of the disk; a zone that failed would stop the payments until a copy was restored in another. |
| Production | Nodes | $232.75 | 18 % | Arm machines, `m8g.large`: $24.18 less; the images are built for x86-64 and would have to be built for both. |
<!-- cost-heaviest:end -->

## What is assumed

Nothing of this was measured in AWS.

<!-- cost-assumptions:start -->
| Each month | Small | Production | Why |
| --- | ---: | ---: | --- |
| The time it is on | 730 hours | 730 hours | The whole month: a year's hours, by twelve. |
| Sent to the internet | 10 GB | 100 GB | The small one, a few people looking at the panel. The production one, a payment a second, day and night (2.6 million), with some 40 kB of answers and webhooks for each. |
| Through the NAT gateways | 10 GB | 50 GB | The webhooks, and what the nodes ask AWS's own services; the images' layers do not go that way. |
| From one zone to another | 50 GB | 500 GB | What the services, the database, Kafka and the observability say to each other across zones. It is charged where it leaves and again where it arrives. |
| The load balancer's capacity units, on average | 0.1 | 1 | A unit is 50 new TLS connections a second, 3,000 open ones or a gigabyte an hour, whichever is more. |
| The nodes' processors above the share a t3 has | 50 processor-hours | 0 processor-hours | The Java services starting, and two versions at once. The production one's machines have their processors whole. |
| The database's copies, beyond its disk's size | 0 GB | 100 GB | As much as the disk's size is kept at no charge; 35 days of changes are taken to need as much again. |
| The control plane's logs | 15 GB | 30 GB | All five kinds, the audit among them, which is most of it. |
| The database's logs | 1 GB | 10 GB | The connections, the slow statements and the errors. |
| Kafka's logs | 1 GB | 5 GB | What its brokers say of themselves; the events are not there. |
| The record of the network's connections | 5 GB | 50 GB | A line for each connection, every ten minutes, whether it was accepted or not. |
| The images kept | 5 GB | 10 GB | The tools' and a few versions of the product's. |
| Requests to the keys | 100,000 requests | 1,000,000 requests | Each time something encrypted is opened: a disk, a Secret, a file of logs. |
| Requests to the secrets | 10,000 requests | 10,000 requests | Terraform at each change, and Kafka for its users. |
<!-- cost-assumptions:end -->

## What is not included

- **Taxes**: the lists are without them.
- **Support**: any of the plans AWS sells.
- **Discounts**: commitments, credits, and what AWS gives for free each month, such as the first 100 GB to the internet.
- **The name**: the domain, and its zone in Route 53.
- **What is the account's** and not the product's ([ADR 255](../adr/0255-what-belongs-to-the-account.md)): the record of
  who does what in it, its alarms, and the bucket that keeps Terraform's state.
- **Growth**: the disks have the size the values say, and the keys one version, to which each year's rotation adds
  another.
- **The people** who would look after it.

## The prices

<!-- cost-prices:start -->
| List, as it was on 2026-12-06 | Published |
| --- | --- |
| [AWSDataTransfer](https://pricing.us-east-1.amazonaws.com/offers/v1.0/aws/AWSDataTransfer/20261119105841/us-east-2/index.csv) | 2026-11-19 |
| [AWSELB](https://pricing.us-east-1.amazonaws.com/offers/v1.0/aws/AWSELB/20261125185832/us-east-2/index.csv) | 2026-11-25 |
| [AWSSecretsManager](https://pricing.us-east-1.amazonaws.com/offers/v1.0/aws/AWSSecretsManager/20261125150145/us-east-2/index.csv) | 2026-11-25 |
| [AmazonCloudWatch](https://pricing.us-east-1.amazonaws.com/offers/v1.0/aws/AmazonCloudWatch/20261125150240/us-east-2/index.csv) | 2026-11-25 |
| [AmazonEC2](https://pricing.us-east-1.amazonaws.com/offers/v1.0/aws/AmazonEC2/20261203190139/us-east-2/index.csv) | 2026-12-03 |
| [AmazonECR](https://pricing.us-east-1.amazonaws.com/offers/v1.0/aws/AmazonECR/20261203144204/us-east-2/index.csv) | 2026-12-03 |
| [AmazonEKS](https://pricing.us-east-1.amazonaws.com/offers/v1.0/aws/AmazonEKS/20261111153557/us-east-2/index.csv) | 2026-11-11 |
| [AmazonMSK](https://pricing.us-east-1.amazonaws.com/offers/v1.0/aws/AmazonMSK/20261126175202/us-east-2/index.csv) | 2026-11-26 |
| [AmazonRDS](https://pricing.us-east-1.amazonaws.com/offers/v1.0/aws/AmazonRDS/20261202142257/us-east-2/index.csv) | 2026-12-02 |
| [AmazonS3](https://pricing.us-east-1.amazonaws.com/offers/v1.0/aws/AmazonS3/20261129213300/us-east-2/index.csv) | 2026-11-29 |
| [AmazonVPC](https://pricing.us-east-1.amazonaws.com/offers/v1.0/aws/AmazonVPC/20261204192521/us-east-2/index.csv) | 2026-12-04 |
| [awskms](https://pricing.us-east-1.amazonaws.com/offers/v1.0/aws/awskms/20261125150214/us-east-2/index.csv) | 2026-11-25 |
<!-- cost-prices:end -->
