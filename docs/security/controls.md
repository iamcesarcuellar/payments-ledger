# Controls and their tests

Each control the product has against the threats of the [threat model](threat-model.md): what it does, where it lives,
the test that fails when it is taken away and the decision that explains it. A control without such a test is not
listed here (ADR 154); what no control covers is in the threat model.

The tests in `backend/tests/.../tests/security` run with `make test-security`; the others with the set named in their
tag, and the panel's with `make test-web` ([testing](../testing.md)). A test named by its class covers every row that
names it; a test named with a method covers that case alone.

## People, sign-in and sessions

| Control | Where | Test | Decision |
| --- | --- | --- | --- |
| After 5 failed sign-ins of an account, or 20 from one address, each attempt waits: 30 seconds, then twice as long each time, up to 15 minutes, answered `429` with the seconds left even for the right password. No failure locks an account for good, and a success forgets its failures. | `Attempts`, table `identity.attempts` | `SignInLimitsTest` | [155](../adr/0155-failed-sign-ins-wait-longer-each-time.md) |
| The counts live in the database, where every instance of the API sees them, under SHA-256 digests of the address and of the client, never either one. | `Attempts` | `SignInLimitsTest.theCountLivesInTheDatabaseUnderDigestsOnly` | [155](../adr/0155-failed-sign-ins-wait-longer-each-time.md) |
| Signing in answers alike, and counts alike, whether or not anybody registered the address. | `AuthController`, `Attempts` | `SignInLimitsTest.anAddressNobodyRegisteredIsAnsweredAsOneSomebodyDid`, `DocumentedProblemsTest` | [155](../adr/0155-failed-sign-ins-wait-longer-each-time.md) |
| People join an organization by invitation, answered alike whether or not anybody registered the address; the invitation becomes a membership once, when its person registers or signs in; only whoever manages owners invites an owner. Nobody is added by the address of an account. | `InvitationService`, `InvitationController` | `InvitationsTest`, `IdentityConcurrencyTest` | [156](../adr/0156-people-join-through-invitations.md) |
| Registrations from one address: 10 free, then a wait of a minute, twice as long each time, up to an hour. | `Attempts` | `SignInLimitsTest.registrationsFromOneAddressWaitPastTen` | [156](../adr/0156-people-join-through-invitations.md) |
| A new password has 15 to 128 characters, with no rule of composition, and is none of the 17,950 commonest passwords, nor the person's address or name. | `PasswordPolicy`, `identity/common-passwords.txt` | `PasswordsTest`, `DocumentedProblemsTest` | [157](../adr/0157-passwords-long-not-common-and-argon2id.md) |
| New hashes are Argon2id; a bcrypt hash is replaced by one at the person's next sign-in. | `PasswordHashing` | `PasswordsTest` | [157](../adr/0157-passwords-long-not-common-and-argon2id.md) |
| A session ends after 2 hours unused or 12 in all; signing out ends it on the server, and its cookie is worth nothing afterwards. | `SessionService` | `RacesAtTheEdgesTest.aSessionEndsAtItsLimitsAndAWriteWithoutItsCsrfTokenIsRefused`, `SessionsTest.signingOutEndsTheSessionOnTheServer` | [158](../adr/0158-host-prefixed-cookies-over-tls.md) |
| The role and the membership are read on every request: a role changed or a membership taken away counts from the next one. | `ActiveOrganizationArgumentResolver` | `SessionsTest.aRoleChangedOrAMembershipTakenAwayCountsFromTheNextRequest` | [158](../adr/0158-host-prefixed-cookies-over-tls.md) |
| The session cookie is HttpOnly and SameSite=Strict, and the CSRF cookie SameSite=Strict; with the setting for TLS on, both are Secure, named with the `__Host-` prefix, with the path `/` and no domain. | `SessionCookie`, `IdentitySecurityConfiguration` | `SessionsTest` | [158](../adr/0158-host-prefixed-cookies-over-tls.md) |
| A write with a session carries the CSRF token in the `X-XSRF-TOKEN` header, matching its cookie; a token in the query or in a form does not count. | `HeaderOnlyCsrfTokenRequestHandler` | `SessionsTest.aWriteWithTheCsrfTokenAsAParameterInsteadOfTheHeaderIsRefused`, `RacesAtTheEdgesTest.aSessionEndsAtItsLimitsAndAWriteWithoutItsCsrfTokenIsRefused` | [159](../adr/0159-the-csrf-token-is-read-only-from-its-header.md) |
| Outside the local stack and the tests, a service with one of the repository's example secrets, or the API while a sample account exists, does not start, and says which settings hold an example without saying their values. | `ExampleSecretsGuard`, `SampleAccountsGuard` | `ExampleSecretsTest`, `PasswordsTest.aSampleAccountStopsTheStartOutsideTheLocalStack` | [160](../adr/0160-example-secrets-stop-the-start-outside-the-local-stack.md) |
| The sign-in page names the sample account, as synthetic, only on a local stack. | `GET /api/v1/auth/settings`, `auth-layout.tsx` | `PasswordsTest.theSettingsTellThePanelTheLimitsAndThatNoSampleAccountWaitsHere`, `web/e2e/security.spec.ts` | [160](../adr/0160-example-secrets-stop-the-start-outside-the-local-stack.md) |

## The API's edge

| Control | Where | Test | Decision |
| --- | --- | --- | --- |
| Requests are counted per session, per API token, and per address for a request with neither; past the count, `429 too-many-requests` with `Retry-After`. A wrong token spends its address's count. The counts an instance keeps in memory are bounded. | `RequestLimits`, `RequestLimitFilter` | `RequestLimitsTest`, `ApiEdgeTest.requestsWithoutACredentialAreCountedPerAddress`, `ApiEdgeTest.aWrongApiTokenSpendsTheCountOfItsAddress` | [161](../adr/0161-requests-are-counted-per-credential-and-per-address.md) |
| A body has at most 1 MiB at the API: one that says a larger length is refused with `413` before it is read, one sent without its length is cut where it passes the limit. | `RequestBodyLimitFilter` | `ApiEdgeTest.aBodyThatSaysItIsOverTheLimitIsRefusedBeforeItIsRead`, `ApiEdgeTest.aBodySentWithoutItsLengthIsCutAtTheLimit` | [162](../adr/0162-requests-have-limits-of-size-and-shape.md) |
| A JSON document nests at most 32 levels deep, with names of at most 256 characters and numbers of at most 64 digits. | `HttpLimitsConfiguration` | `ApiEdgeTest.aJsonDocumentPastItsLimitsOfShapeIsRefused` | [162](../adr/0162-requests-have-limits-of-size-and-shape.md) |
| Every list a request takes has a most. | The requests' constraints, `EndpointService` | `ApiEdgeTest.aListLongerThanItsMostIsRefused` | [162](../adr/0162-requests-have-limits-of-size-and-shape.md) |
| Each operation reads only the content type it declares (`415` otherwise), and a method no operation takes is refused (`405`), TRACE included. | The operations' mappings, `ProblemHandler` | `ApiEdgeTest.onlyTheContentTypeAnOperationExpectsIsRead`, `ApiEdgeTest.aMethodNoOperationTakesIsRefused` | [162](../adr/0162-requests-have-limits-of-size-and-shape.md) |
| No error tells anything of the inside: no trace, SQL, class or path of the server; the open health endpoint says only whether the service is up. | `ProblemHandler`, `ProblemSecurityHandlers`, the health endpoint's settings | `ApiEdgeTest.noErrorTellsAnythingOfTheInside`, `ApiEdgeTest.healthSaysUpAndNothingMore` | [163](../adr/0163-security-headers-and-errors-that-tell-nothing-inside.md) |
| Every answer of the API carries a content security policy that runs nothing and may not be framed, `nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer`, a permissions policy and the resource policy of the same origin; strict transport security only once the request arrived over TLS. | `SecurityConfiguration` of the API | `ApiEdgeTest.everyAnswerOfTheApiCarriesTheSecurityHeaders`, `ApiEdgeTest.anAnswerToARequestThatArrivedOverTlsAsksBrowsersToKeepToIt` | [163](../adr/0163-security-headers-and-errors-that-tell-nothing-inside.md) |
| Signatures, digests and secrets are compared in constant time: no product code compares arrays of bytes or characters with a method that stops at the first difference. | Every comparison, through `MessageDigest.isEqual` | `ArchitectureTest.noArrayOfBytesIsComparedByAMethodThatStopsAtTheFirstDifference` | [164](../adr/0164-secrets-and-digests-are-compared-in-constant-time.md) |

## The panel

| Control | Where | Test | Decision |
| --- | --- | --- | --- |
| The panel's pages carry a content security policy with no inline code, nothing from another origin and no framing, `nosniff`, `X-Frame-Options: DENY`, a referrer policy of the same origin, a permissions policy, and strict transport security only over HTTPS; the server does not say its version. | `web/nginx/nginx.conf` | `web/e2e/security.spec.ts` | [163](../adr/0163-security-headers-and-errors-that-tell-nothing-inside.md) |
| The browser refuses nothing on any route or dialog of the panel under that policy. | The panel's code | `web/e2e/layout.spec.ts` | [163](../adr/0163-security-headers-and-errors-that-tell-nothing-inside.md) |
