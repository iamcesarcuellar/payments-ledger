# 154. A threat model in the repository, and a test for every control

[Español](../es/adr/0154-a-threat-model-and-a-test-for-every-control.md)

- Status: accepted
- Date: 2026-12-02

## Context

Security was looked after one feature at a time: each module checked its own permissions, signatures and limits. With
the repository public, a reader needs to see the whole: what is protected, from whom, through which doors, and which
control answers each threat. A control that no test exercises can be removed or broken without anyone noticing, and a
document that lists controls without tests claims more than it shows.

## Considered options

1. Describe the controls in each module's documentation.
2. One threat model in `docs/security`, per boundary: threats, the control, the test that covers it and what is not
   covered; every control listed has a test that fails when the control is removed.

## Decision

Option 2. The model lives in [docs/security/threat-model.md](../security/threat-model.md) and is updated with the code
that changes a control. A control is listed only with the test that covers it. Before a control is listed, it is removed
once by hand and the test is seen to fail; a control that no test catches gets a test first. What is not covered is
listed with equal weight, and so is what a real operator must add. A finding that stays open is described in the model
only in general terms.

## Consequences

- The model claims only what a test shows.
- Changing a control means changing its line in the model, its test, or both.
- The model is a description of this repository, not a certification or a claim of conformance with any standard.
