# Security policy

## Reporting a vulnerability

Report a vulnerability privately, through GitHub's private vulnerability reporting: open the repository's **Security**
tab and choose **Report a vulnerability**. Please do not open a public issue, a pull request or a discussion about it.

Say what you found and where (a file, an endpoint, an image, a workflow), and how to reproduce it.

## What this repository is

The project is in development and has published no version yet. It runs against simulators of its own, with synthetic
data: nothing in it connects to a real payment rail, bank or institution. Reports are taken against the `main` branch:
the code, its dependencies, the images it builds, its compose file and its CI.

## What is covered, and what is not

[docs/security](docs/security/README.md) holds the threat model, each control with the test that fails when the control
is taken away, and what the product keeps about people. The threat model also lists what it does not cover, and what
whoever runs the product must add, TLS and the custody of the keys among them. How the first two would be in AWS is
[described as code](docs/operations/cloud.md), which has never been applied. The chart's network policies are enforced
on the local cluster; the signing of the images is written, and no image has been signed yet. The simulated rail's and
bank's own API has no authentication, on purpose: it is a tool for the local stack and for demonstrations
([ADR 34](docs/adr/0034-the-simulated-rail.md), [ADR 247](docs/adr/0247-the-way-in-is-a-network-load-balancer.md)),
and the cloud code has it in both sizes, where whoever can open the panel reaches it.

How a finding of the dependencies, the images or the scan of the stack is handled, and when one breaks the CI, is in
[ADR 182](docs/adr/0182-what-a-finding-breaks-and-how-an-exception-is-kept.md), with
[ADR 183](docs/adr/0183-a-passive-scan-of-the-stack-under-test.md) for the scan and
[ADR 187](docs/adr/0187-image-bases-pinned-by-digest-and-patched-by-a-new-base.md) for the images' bases.
