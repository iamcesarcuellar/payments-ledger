# Security policy

## Reporting a vulnerability

Report a vulnerability privately, through GitHub's private vulnerability reporting: open the repository's **Security**
tab and choose **Report a vulnerability**. Please do not open a public issue, a pull request or a discussion about it.

Say what you found and where (a file, an endpoint, an image, a workflow), and how to reproduce it. The conversation
goes on in the private advisory, and the advisory is published once its fix is on main.

## What this repository is

The project is in development and has published no version yet. It runs against simulators of its own, with synthetic
data: nothing in it connects to a real payment rail, bank or institution. Reports are taken against the `main` branch:
the code, its dependencies, the images it builds, its compose file and its CI.

## What is covered, and what is not

[docs/security](docs/security/README.md) holds the threat model, each control with the test that fails when the control
is taken away, and what the product keeps about people. The threat model also lists what it does not cover, and what
whoever runs the product must add: TLS, the custody of the keys and the watch over attacks. How the first two would be
in AWS is [described as code](docs/operations/cloud.md), which has never been applied. The chart's network rules are
enforced on the local cluster; the signing of the images is written, and no image has been signed yet. The simulated
rail's and bank's own consoles have no authentication on purpose: they are tools of the local stack and of a
demonstration, not part of the product.

How a finding of the dependencies, the images or the scan of the stack is handled, and when one breaks the CI, is in
[ADR 182](docs/adr/0182-what-a-finding-breaks-and-how-an-exception-is-kept.md).
