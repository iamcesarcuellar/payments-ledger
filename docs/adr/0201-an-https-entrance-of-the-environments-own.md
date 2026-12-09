# 201. An HTTPS entrance of the environment's own

[Español](../es/adr/0201-an-https-entrance-of-the-environments-own.md)

- Status: accepted; amended by [ADR 247](0247-the-way-in-is-a-network-load-balancer.md)
- Date: 2026-12-03

## Context

The panel and the API behave as they would in a real environment only over HTTPS: their cookies are `Secure` under the
`__Host-` prefix (ADR 158), strict transport is sent, and the API trusts as the client's address only what the proxies
in front of it say (ADR 161). The chart leaves the way in to the environment (ADR 190). The local environment needs one
that a browser on this machine reaches by a name, that ends TLS with a certificate nobody has to buy or register, and
that installs nothing a third party publishes into the cluster.

## Considered options

1. An ingress controller from a third party's chart, with its own resources and admission hooks.
2. The Gateway API, with one of its implementations.
3. `kubectl port-forward` to the panel, over plain HTTP.
4. A web server of the environment's own, from the image the panel already uses, that ends TLS and forwards to the
   panel and the API, published on a port of the node.

## Decision

Option 4, the `entrance` module (`deploy/terraform/modules/entrance`).

- **The address** is `https://payments-ledger.localhost:8704`: a name under `.localhost` points to this machine without
  touching its hosts file, and the port listens on 127.0.0.1 only (ADR 195). The node publishes the entrance's
  NodePort Service (30704) on it.
- **The server** is nginx from the web server image `compose.yaml` pins, run without root, on a read-only file system,
  under the namespace's restricted Pod Security. It speaks TLS 1.2 and 1.3; a plain HTTP request on its port is
  refused. The API's paths go to the API's Service, every other path to the panel's, each by its full name; it sends
  `X-Forwarded-Proto: https` and, as `X-Forwarded-For`, only the address that reached it, so a client cannot pass on an
  address of its choosing.
- **The certificate** is signed by an authority of the environment's own, both made by Terraform's tls provider
  (ADR 198). It names `payments-ledger.localhost`, `localhost`, and the node's name on the cluster's Docker network, by
  which the checks and the operations in containers there reach it. The authority's certificate is written to
  `target/cluster/authority.crt`: the browser warns once, unless whoever runs it chooses to trust that file; curl trusts
  it with `--cacert` or `CURL_CA_BUNDLE`.
- **The product's values** (`deploy/chart/values-local.yaml`) turn on its `Secure` cookies, trust the pods' network as
  proxies (the entrance, and the panel's server in front of the API), and let only the entrance reach the panel and
  the API from outside the release (ADR 202).

## Consequences

- The rehearsal checks over HTTPS what the development stack cannot show over plain HTTP: strict transport, both
  cookies under `__Host-`, plain HTTP refused, and the sign-in recorded from this machine's address while a forged
  `X-Forwarded-For` is ignored (`make test-cluster`'s `https`).
- The certificate is good only on this machine; a real environment brings its own entrance and certificate.
- The address seen by the API is this machine's as the cluster's network sees it, the gateway of its Docker network.
