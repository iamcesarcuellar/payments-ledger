# Security policy

[Español](SECURITY.es.md)

How to report a vulnerability, and what this repository covers, for whoever finds one.

## Reporting a vulnerability

Report a vulnerability privately, through GitHub's private vulnerability reporting: open the repository's **Security**
tab and choose **Report a vulnerability**. Please do not open a public issue, a pull request or a discussion about it.

Say what you found and where (a file, an endpoint, an image, a workflow), and how to reproduce it.

## What this repository is

The project's first version is 1.0.0, and it has never run in production. It runs against simulators of its own, with
synthetic data: nothing in it connects to a real payment rail, bank or institution. Reports are taken against the latest
version and the `main` branch: the code, its dependencies, the images it builds and publishes, its compose file and its
CI.

## What is covered, and what is not

[docs/security](docs/security/README.md) holds the threat model, each control with the test that fails when the control
is taken away, and what the product keeps about people. The threat model lists what it does not cover, and ends with
[what whoever runs the product must add](docs/security/threat-model.md#what-a-real-operator-must-add). The simulated
rail's and bank's own API has no authentication, on purpose: it is a tool for the local stack and for demonstrations
([ADR 34](docs/adr/0034-the-simulated-rail.md), [ADR 247](docs/adr/0247-the-way-in-is-a-network-load-balancer.md)),
and [the cloud code](docs/operations/cloud.md), which has never been applied, has it in both sizes, where whoever can
open the panel reaches it.

How a finding of the dependencies, the images or the scan of the stack is handled, and when one breaks the CI, is in
[ADR 182](docs/adr/0182-what-a-finding-breaks-and-how-an-exception-is-kept.md), with
[ADR 183](docs/adr/0183-a-passive-scan-of-the-stack-under-test.md) for the scan and
[ADR 187](docs/adr/0187-image-bases-pinned-by-digest-and-patched-by-a-new-base.md) for the images' bases.
