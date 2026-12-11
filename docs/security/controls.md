# Controls and their tests

[Español](../es/security/controls.md)

Each control the product has against the threats of the [threat model](threat-model.md), for whoever reviews them: what
it does, where it lives, the test that fails when it is taken away and the decision that explains it. A control without such a test is not
listed here (ADR 154); what no control covers is in the threat model.

The tests in `backend/tests/.../tests/security` run with `make test-security`; the others with the set named in their
tag, and the panel's with `make test-web` ([testing](../testing.md)). A test named by its class covers every row that
names it; a test named with a method covers that case alone.

## People, sign-in and sessions

| Control | Where | Test | Decision |
| --- | --- | --- | --- |
| Past 5 failed sign-ins of an account, or 20 from one origin (the network address a request comes from), each further failure makes the next attempt wait: 30 seconds, then twice as long each time, up to 15 minutes, answered `429` with the seconds left even for the right password. No failure locks an account for good, and a success forgets the account's failures. | `Attempts`, table `identity.attempts` | `SignInLimitsTest` | [155](../adr/0155-failed-sign-ins-wait-longer-each-time.md) |
| The counts live in the database, where every instance of the API sees them, under SHA-256 digests of the e-mail address and of the origin, never either one. | `Attempts` | `SignInLimitsTest.theCountLivesInTheDatabaseUnderDigestsOnly` | [155](../adr/0155-failed-sign-ins-wait-longer-each-time.md) |
| Signing in answers alike, and counts alike, whether or not anybody registered the e-mail address. | `AuthController`, `Attempts` | `SignInLimitsTest.anAddressNobodyRegisteredIsAnsweredAsOneSomebodyDid`, `DocumentedProblemsTest` | [155](../adr/0155-failed-sign-ins-wait-longer-each-time.md) |
| People join an organization by invitation, answered alike whether or not anybody registered the e-mail address; the invitation becomes a membership once, when its person registers, signs in or asks who they are; only whoever manages owners invites an owner. Nobody is added by the e-mail address of an account. | `InvitationService`, `InvitationController` | `InvitationsTest`, `IdentityConcurrencyTest` | [156](../adr/0156-people-join-through-invitations.md) |
| Past 10 registration attempts from one origin, each further one makes the next wait: a minute, then twice as long each time, up to an hour. | `Attempts` | `SignInLimitsTest.registrationsFromOneAddressWaitPastTen` | [156](../adr/0156-people-join-through-invitations.md) |
| A new password has 15 to 128 characters, with no rule of composition, and is none of the 17,950 commonest passwords, nor the person's e-mail address or name. | `PasswordPolicy`, `identity/common-passwords.txt` | `PasswordsTest`, `DocumentedProblemsTest` | [157](../adr/0157-passwords-long-not-common-and-argon2id.md) |
| New hashes are Argon2id; a bcrypt hash is replaced by one at the person's next sign-in. | `PasswordHashing` | `PasswordsTest` | [157](../adr/0157-passwords-long-not-common-and-argon2id.md) |
| A person changes their own password only by giving the current one: a wrong one changes nothing and counts as a failed sign-in of the account and of the origin, with the same waits; the new one meets the policy above; every other session of theirs ends, and this one goes on; an API token changes nobody's. | `MeController`, `PasswordService`, `Attempts` | `PasswordChangeTest` | [205](../adr/0205-a-person-changes-their-own-password.md) |
| A session ends after 2 hours unused or 12 in all; signing out ends it on the server, and its cookie is worth nothing afterwards. | `SessionService` | `RacesAtTheEdgesTest.aSessionEndsAtItsLimitsAndAWriteWithoutItsCsrfTokenIsRefused`, `SessionsTest.signingOutEndsTheSessionOnTheServer` | [158](../adr/0158-host-prefixed-cookies-over-tls.md) |
| The role and the membership are read on every request: a role changed or a membership taken away counts from the next one. | `ActiveOrganizationArgumentResolver` | `SessionsTest.aRoleChangedOrAMembershipTakenAwayCountsFromTheNextRequest` | [158](../adr/0158-host-prefixed-cookies-over-tls.md) |
| The session cookie is HttpOnly and SameSite=Strict, and the CSRF cookie SameSite=Strict; with the setting for TLS on, both are Secure, named with the `__Host-` prefix, with the path `/` and no domain. | `SessionCookie`, `IdentitySecurityConfiguration` | `SessionsTest` | [158](../adr/0158-host-prefixed-cookies-over-tls.md) |
| A write with a session carries the CSRF token in the `X-XSRF-TOKEN` header, matching its cookie; a token in the query or in a form does not count. | `HeaderOnlyCsrfTokenRequestHandler` | `SessionsTest.aWriteWithTheCsrfTokenAsAParameterInsteadOfTheHeaderIsRefused`, `RacesAtTheEdgesTest.aSessionEndsAtItsLimitsAndAWriteWithoutItsCsrfTokenIsRefused` | [159](../adr/0159-the-csrf-token-is-read-only-from-its-header.md) |
| Outside the local stack and the tests, a service with one of the repository's example secrets, or the API while a sample account exists, does not start, and says which settings hold an example without saying their values. | `ExampleSecretsGuard`, `SampleAccountsGuard` | `ExampleSecretsTest`, `PasswordsTest.aSampleAccountStopsTheStartOutsideTheLocalStack` | [160](../adr/0160-example-secrets-stop-the-start-outside-the-local-stack.md) |
| The sign-in page names the sample account, as synthetic, only on a local stack. | `GET /api/v1/auth/settings`, `auth-layout.tsx` | `PasswordsTest.theSettingsTellThePanelTheLimitsAndThatNoSampleAccountWaitsHere`, `web/e2e/security.spec.ts` | [160](../adr/0160-example-secrets-stop-the-start-outside-the-local-stack.md) |

## Organizations and API tokens

| Control | Where | Test | Decision |
| --- | --- | --- | --- |
| Every query of an organization's data carries the active organization: in every operation that takes an identifier, another organization's answers `404` and reads and writes nothing of that organization, and no answer carries its identifiers; whoever is not a member of the organization asked for gets `404` too. | `ActiveOrganizationArgumentResolver`, every repository's queries | `IsolationTest`, `PermissionsTest` | [8](../adr/0008-active-organization.md) |
| An API token does at most what its scopes allow and what its creator's role grants at each request, and never what only a person does ([a token](../api/README.md#creating-a-token)). | `ApiTokenService`, `PermissionInterceptor`, `RolePermissions` | `PermissionsTest`, `TokenReportAndTrailAnswersTest.aCreatorWhoseRoleIsLoweredNarrowsTheirTokenToWhatTheNewRoleGrants` | [101](../adr/0101-api-tokens-with-a-fingerprint-and-scopes.md), [102](../adr/0102-what-only-a-person-does.md) |

## The API's edge

| Control | Where | Test | Decision |
| --- | --- | --- | --- |
| Requests are counted per session, per API token and per origin, those with a wrong token against their origin, and answered `429` past the count ([the limits](../api/README.md#limits)); the counts an instance keeps in memory are bounded. | `RequestLimits`, `RequestLimitFilter`, `CredentialAuthenticationFilter` | `RequestLimitsTest`, `ApiEdgeTest.requestsWithoutACredentialAreCountedPerAddress`, `ApiEdgeTest.aWrongApiTokenSpendsTheCountOfItsAddress` | [161](../adr/0161-requests-are-counted-per-credential-and-per-address.md) |
| A body has at most 1 MiB ([the limits](../api/README.md#limits)): one that says a larger length is refused before it is read, and one sent without its length is cut at the limit. | `RequestBodyLimitFilter` | `ApiEdgeTest.aBodyThatSaysItIsOverTheLimitIsRefusedBeforeItIsRead`, `ApiEdgeTest.aBodySentWithoutItsLengthIsCutAtTheLimit` | [162](../adr/0162-requests-have-limits-of-size-and-shape.md) |
| A JSON document nests no deeper than [the limits](../api/README.md#limits) say, with names of at most 256 characters and numbers of at most 64 digits. | `HttpLimitsConfiguration` | `ApiEdgeTest.aJsonDocumentPastItsLimitsOfShapeIsRefused` | [162](../adr/0162-requests-have-limits-of-size-and-shape.md) |
| Every list a request takes has a most ([the limits](../api/README.md#limits)). | The requests' constraints, `PostingService`, `EndpointService` | `ApiEdgeTest.aListLongerThanItsMostIsRefused` | [162](../adr/0162-requests-have-limits-of-size-and-shape.md) |
| Each operation reads only the content type it declares, and a method no operation takes is refused, TRACE included ([the limits](../api/README.md#limits)). | The operations' mappings, `ProblemHandler` | `ApiEdgeTest.onlyTheContentTypeAnOperationExpectsIsRead`, `ApiEdgeTest.aMethodNoOperationTakesIsRefused` | [162](../adr/0162-requests-have-limits-of-size-and-shape.md) |
| No error tells anything of the inside: no trace, SQL, class or path of the server; the open health endpoint says only whether the service is up, and the names of its two probes. | `ProblemHandler`, `ProblemSecurityHandlers`, the health endpoint's settings | `ApiEdgeTest.noErrorTellsAnythingOfTheInside`, `ApiEdgeTest.healthSaysUpAndNothingMore` | [163](../adr/0163-security-headers-and-errors-that-tell-nothing-inside.md) |
| Each service starts with the settings these controls name, which the tests' application does not read: no service shows its health's components or details, nor exposes a management endpoint beyond those its documents name, and only the API believes a proxy, and only one the operator names; the API's sessions, cookie, passwords, waits and body have the values above, and its counts and strict transport those of ADR 161 and 163. | Each service's `application.yaml`, `ledger-defaults.yaml` | `ProductSettingsTest` | [161](../adr/0161-requests-are-counted-per-credential-and-per-address.md), [163](../adr/0163-security-headers-and-errors-that-tell-nothing-inside.md) |
| Every answer that passes the API's security filter chain, on every path but the rail's endpoints (`/rail/**`), carries a content security policy that runs nothing and may not be framed, `nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer`, a permissions policy and the resource policy of the same origin; strict transport security only once the request arrived over TLS. A body refused for its declared length is answered before that chain, with `nosniff` and `no-store`. | `SecurityConfiguration` of the API | `ApiEdgeTest.everyAnswerOfTheApiCarriesTheSecurityHeaders`, `ApiEdgeTest.anAnswerToARequestThatArrivedOverTlsAsksBrowsersToKeepToIt` | [163](../adr/0163-security-headers-and-errors-that-tell-nothing-inside.md) |
| Signatures, digests and secrets are compared in constant time: no product code compares arrays of bytes or characters with a method that stops at the first difference. | `MessageDigest.isEqual`; passwords by their encoder and CSRF tokens by the framework; sessions and API tokens are found by their SHA-256 and never compared | `ArchitectureTest.noArrayOfBytesIsComparedByAMethodThatStopsAtTheFirstDifference` | [164](../adr/0164-secrets-and-digests-are-compared-in-constant-time.md) |

## The panel

| Control | Where | Test | Decision |
| --- | --- | --- | --- |
| The panel's pages carry a content security policy with no inline code, nothing from another origin and no framing, `nosniff`, `X-Frame-Options: DENY`, a referrer policy of the same origin, a permissions policy, and strict transport security only over HTTPS; the server does not say its version. | `web/nginx/nginx.conf` | `web/e2e/security.spec.ts` | [163](../adr/0163-security-headers-and-errors-that-tell-nothing-inside.md) |
| The browser refuses nothing on any route of the signed-in panel, or in any dialog, under that policy. | The panel's code | `web/e2e/layout.spec.ts` | [163](../adr/0163-security-headers-and-errors-that-tell-nothing-inside.md) |
| The panel puts no HTML, code or address made of data into the page: no `dangerouslySetInnerHTML`, `innerHTML` or `document.write`, no address attribute or navigation made of an expression, no `eval`. | `web/eslint.config.js` | `make lint` (ESLint), `web/e2e/security.spec.ts` | [169](../adr/0169-the-panel-puts-no-html-made-of-data-into-the-page.md) |

## What the product reads and serves

| Control | Where | Test | Decision |
| --- | --- | --- | --- |
| The rail's and the bank's XML is read with no document type, no external entity, no entity expansion and no XInclude, at most 32 levels deep and 32 MiB long, by the ledger and by the simulator. | `Xml` of the payments' rail and of the simulator | `XmlAttacksTest`, `RailMessagesPropertyTest` | [165](../adr/0165-xml-and-answers-are-read-within-limits.md) |
| Every answer of a participant, and of the rail but for its settlement files, is read up to 1 MiB; every answer of the bank and of the rail's settlement files up to 32 MiB; and no further. | `BoundedBody`, `SimulatorRail`, `SimulatorBank`, `SimulatorSettlementFiles`, the simulator's `ParticipantClient` | `XmlAttacksTest.anAnswerIsReadUpToItsLimitAndNoFurther` | [165](../adr/0165-xml-and-answers-are-read-within-limits.md) |
| A text of a CSV report that starts with `=`, `+`, `-`, `@`, a tab or a carriage return is written with an apostrophe before it; numbers, instants and identifiers are written as they are. | `Csv` | `DownloadsTest.aTextThatStartsAsAFormulaIsWrittenAsTextAndAmountsStayNumbers` | [166](../adr/0166-a-csv-text-that-starts-as-a-formula-is-written-as-text.md) |
| Every file leaves as an attachment of its one content type, with `nosniff` and `no-store`, under a name the service makes of its own values and cuts to letters, digits, dots, hyphens and underscores; no other class names a download; the panel cuts a name the same way before it saves a file. | `Downloads`, `web/src/lib/api.ts` | `DownloadsTest`, `web/src/lib/file-name.test.ts` | [167](../adr/0167-every-download-is-named-and-typed-in-one-place.md) |
| Every SQL text is made of the code's own pieces: every value goes in as a parameter. | Every repository | `SqlTextTest` | [168](../adr/0168-a-check-fails-on-sql-made-with-a-pasted-value.md) |

## Webhooks and the rail's calls

| Control | Where | Test | Decision |
| --- | --- | --- | --- |
| A webhook destination's URL is an absolute `http` or `https` one with a host, of at most 2000 characters, without user information, a fragment or spaces; any other is refused with `webhook-url-invalid`, and nothing is created. | `EndpointService` | `WebhookAndReconciliationAnswersTest.aDestinationWhoseAddressIsNotAPlainWebUrlIsRefused` | [170](../adr/0170-webhook-destinations-never-point-inside-a-network.md) |
| A destination's host resolves only to public addresses, checked when it is created and at each attempt ([where a destination may point](../events/webhooks.md#where-a-destination-may-point)). | `DestinationPolicy`, `EndpointService`, `WebhookTransport` | `WebhookDestinationsTest` | [170](../adr/0170-webhook-destinations-never-point-inside-a-network.md) |
| A receiver inside the network is reached only when a local stack or the tests name it ([where a destination may point](../events/webhooks.md#where-a-destination-may-point)). | `DestinationPolicy`, `ledger.webhooks.internal-receivers` | `WebhookDestinationsTest.aNamedReceiverInsideIsAllowedOnlyOnALocalStackOrInTheTests` | [170](../adr/0170-webhook-destinations-never-point-inside-a-network.md) |
| No redirect is followed, and an attempt, the lookup of its name included, keeps to its time and to the most of the answer it reads ([deliveries](../events/webhooks.md#deliveries)). | `WebhookTransport` | `WebhookDestinationsTest.noRedirectIsFollowed`, `WebhookDestinationsTest.anAttemptEndsWithinItsTimeAndReadsNoMoreOfTheAnswerThanItsMost` | [170](../adr/0170-webhook-destinations-never-point-inside-a-network.md) |
| The simulated rail delivers only to the hosts its configuration names, when a participant enrolls and at each delivery. | `SimulatorProperties`, `AdminController`, `ParticipantClient` of the simulator | `SimulatorDeliveriesTest` | [170](../adr/0170-webhook-destinations-never-point-inside-a-network.md) |
| A delivery is signed, and the guide's example of verification refuses a timestamp more than 5 minutes away ([verifying a delivery](../events/webhooks.md#verifying-a-delivery)). | `WebhookSignatures`, `docs/events/webhooks.md` | `WebhookSignaturesTest`, `WebhookSignaturePropertyTest` | [171](../adr/0171-a-webhook-signature-is-checked-within-five-minutes.md) |
| An attempt that was not answered shows `unreachable`, and nothing of why ([deliveries](../events/webhooks.md#deliveries)). | `DeliverySender`, `WebhookController` | `WebhookDestinationsTest.anAttemptThatDidNotReachItsDestinationDoesNotTellWhy`, `TimeoutsTest` | [172](../adr/0172-an-unreachable-attempt-tells-nothing-of-why.md) |
| A message to the rail's endpoints from a participant the ledger does not know is refused with `401 rail-signature-invalid` before it is read; a transfer delivered twice is one payment, with the same answer. | `RailEndpoints`, `RailSignatures`, `IncomingPaymentService` | `DocumentedProblemsTest.aRailMessageWithoutTheSignatureOfAParticipantIsRefused`, `OutOfOrderTest.aPaymentDeliveredTwiceIsOnePaymentWithTheSameAnswer` | [42](../adr/0042-signed-rail-messages.md), [36](../adr/0036-one-effect-per-rail-message.md) |

## Secrets at rest

| Control | Where | Test | Decision |
| --- | --- | --- | --- |
| A webhook's secret and an organization's key with the rail are kept sealed with AES-256-GCM, under the active key of the configuration and a fresh nonce, bound to their table, column and row: a value altered, or moved to another row, does not open. | `SecretBox`, `EndpointService`, `RailKeys` | `SecretBoxTest`, `SecretsAtRestTest` | [173](../adr/0173-secrets-the-product-reads-back-are-sealed-by-the-application.md) |
| The simulator keeps each participant's key and each test receiver's secret sealed under a key of its own, which the ledger does not hold. | `ParticipantKeys`, `WebhookReceiver` of the simulator | `RailEnrollmentTest`, `DatabaseUpgradeTest` | [173](../adr/0173-secrets-the-product-reads-back-are-sealed-by-the-application.md) |
| The database refuses a webhook's secret, a key with the rail, a participant's key or a receiver's secret that is not sealed. | Checks `endpoints_secret_sealed`, `rail_keys_sealed`, `participants_key_sealed`, `receivers_secret_sealed` | Their guarantee cases (`make test-guarantees`) | [173](../adr/0173-secrets-the-product-reads-back-are-sealed-by-the-application.md) |
| Keys can be rotated: a value sealed under a key still listed opens; the migration jobs seal every value again under the active key; a key taken off the list opens nothing. A wrong list of keys is refused before the service starts, and no message names a key's value. | `SecretBox`, `LedgerMigrations`, `RailMigrations` | `SecretBoxTest`, `DatabaseUpgradeTest` | [173](../adr/0173-secrets-the-product-reads-back-are-sealed-by-the-application.md) |
| What was kept before is sealed once, by the first run of the migration jobs, with nothing lost; without the old signing root they stop rather than lose a key; run again, they change nothing. | `SealSecrets`, `SealRailSecrets` | `DatabaseUpgradeTest` | [173](../adr/0173-secrets-the-product-reads-back-are-sealed-by-the-application.md), [174](../adr/0174-each-participant-brings-its-own-key-to-the-rail.md) |
| Each organization's key with the rail is its own, 32 random bytes made by the ledger, sealed before the rail is called and given to it only in the enrollment; an enrollment of the same reference with another key is refused and changes nothing. | `RailKeys`, `ParticipantService`, `AdminController` of the simulator | `SecretsAtRestTest`, `RailEnrollmentTest` | [174](../adr/0174-each-participant-brings-its-own-key-to-the-rail.md) |
| Passwords, API tokens and sessions are kept as hashes only: no row of identity holds one as it was given. | `PasswordHashing`, `ApiTokenService`, `SessionService` | `SecretsAtRestTest.passwordsTokensAndSessionsAreKeptAsHashesOnly` | [101](../adr/0101-api-tokens-with-a-fingerprint-and-scopes.md), [157](../adr/0157-passwords-long-not-common-and-argon2id.md) |

## The ledger's past

| Control | Where | Test | Decision |
| --- | --- | --- | --- |
| The ledger's entries and their lines, and its seals with their members and totals, refuse UPDATE, DELETE and TRUNCATE by trigger. | Their triggers, such as `entries_append_only` and `entries_no_truncate` ([the guarantees](../guarantees.md)) | Their guarantee cases (`make test-guarantees`) | [21](../adr/0021-journal-entry-model.md), [107](../adr/0107-the-canonical-form-and-the-chain.md) |
| A change to any field of a sealed entry or of one of its lines makes the verification fail and name that entry. | `SealService`, `CanonicalForm` | `SealsPropertyTest` | [106](../adr/0106-seals-by-membership-not-by-ranges.md), [107](../adr/0107-the-canonical-form-and-the-chain.md), [109](../adr/0109-what-the-verification-detects.md) |
| The operators' command, `make seals-verify`, ends with an error while a seal does not match its entries, and names the entry that changed. | `SealsEndpoint`, on the worker's management endpoint | `SealsEndpointTest` | [83](../adr/0083-event-operations-on-the-worker.md), [109](../adr/0109-what-the-verification-detects.md) |

## The database's roles

| Control | Where | Test | Decision |
| --- | --- | --- | --- |
| Each service logs in with a role of its own, which owns nothing, has no power of its own and is a member of no role; the owner of the schemas cannot log in. | `V040__database_roles.sql`, each module's grants right after it, and the grants of later migrations | `DatabaseRolesTest` | [176](../adr/0176-each-service-connects-with-a-role-of-its-own.md) |
| No service's role may create anything, truncate, add triggers or references, or maintain a table, nor update or delete what the triggers keep; with each role, every attempt to change the past or to switch the guards off is refused for want of the right. | The grants | `DatabaseRolesTest.noServiceRoleMayCreateTruncateTriggerOrReference`, `DatabaseRolesTest.whatTheTriggersKeepNoRoleMayUpdateOrDelete`, `DatabaseRolesTest.eachRoleTriesToChangeThePastAndToSwitchTheGuardsOffAndIsRefused` | [176](../adr/0176-each-service-connects-with-a-role-of-its-own.md) |
| The simulator's role reaches nothing of the ledger, and the ledger's roles nothing of the simulator. | The grants | `DatabaseRolesTest.theSimulatorReachesNothingOfTheLedgerAndTheLedgerNothingOfTheSimulator` | [176](../adr/0176-each-service-connects-with-a-role-of-its-own.md) |
| The migrations run apart, as the owner, in two jobs that alone hold the administrator's password; every object of the product belongs to the owner. | `SchemaMigrations`, `LedgerMigrations`, `RailMigrations`; the jobs `migrate` and `simulator-migrate` | `DatabaseRolesTest.theOwnerOwnsEverySchemaOfTheProductAndEverythingInItAndNoServiceOwnsAnything`, `DatabaseUpgradeTest` | [176](../adr/0176-each-service-connects-with-a-role-of-its-own.md) |
| Each service of both stacks logs in as its own role. | `compose.yaml` | `ContainersTest` | [176](../adr/0176-each-service-connects-with-a-role-of-its-own.md) |

## Containers

| Control | Where | Test | Decision |
| --- | --- | --- | --- |
| Every service of the product, in the development stack and in the stack under test, runs as a named user without privileges, on a read-only file system with a temporary space of its own, without capabilities, without gaining privileges and with at most 512 processes; each exception is named with its reason. | `compose.yaml` | `ContainersTest` | [177](../adr/0177-containers-run-without-privileges-on-read-only-file-systems.md) |
| Ports are published only on 127.0.0.1, and none of a service that keeps data; no container uses the host's network, mounts Docker's socket, runs privileged or restarts by itself. | `compose.yaml` | `ContainersTest` | [177](../adr/0177-containers-run-without-privileges-on-read-only-file-systems.md) |

## The worker's operations

| Control | Where | Test | Decision |
| --- | --- | --- | --- |
| Every operation of the worker's management endpoint but its health asks for its operations token as a bearer token, compared in constant time; without it, or with another, `401 authentication-required` before the operation runs, in every worker of the stack. | `OperationsTokenFilter` | `WorkerOperationsTokenTest`, `OperationsTokenTest` | [178](../adr/0178-the-workers-operations-ask-for-a-token.md) |
| A token shorter than 16 characters stops the worker's start, without naming it; the repository's example token stops it outside the local stack. | `OperationsTokenFilter`, `ExampleSecretsGuard` | `WorkerOperationsTokenTest`, `ExampleSecretsTest` | [178](../adr/0178-the-workers-operations-ask-for-a-token.md), [160](../adr/0160-example-secrets-stop-the-start-outside-the-local-stack.md) |

## Logs

| Control | Where | Test | Decision |
| --- | --- | --- | --- |
| The driver keeps the database's detail, where a refused row's values are told, out of its exceptions' messages, in every pool of every service and in every connection of the migration jobs. | `DatabaseErrorDetail`, `SchemaMigrations` | `DatabaseErrorDetailTest` | [179](../adr/0179-no-log-carries-a-secret-or-a-persons-data.md) |
| Every database logs its errors without their detail, hint, query or context, and without the statement that failed. | `compose.yaml` | `ContainersTest.everyDatabaseLogsItsErrorsWithoutTheirDetailOrTheirStatement` | [179](../adr/0179-no-log-carries-a-secret-or-a-persons-data.md) |
| The panel's web server's access log keeps no query, cookie or body of a request, and the route of the simulator's API, whose key resolutions carry a document in their query, logs only critical errors. | `web/nginx/nginx.conf`, `web/nginx/conf.d/simulator.conf` | `AwayTest` with the check of the logs | [179](../adr/0179-no-log-carries-a-secret-or-a-persons-data.md) |
| After the end-to-end tests, no log of a service of the stack under test carries, as a whole word, a value of the run that the check looks for ([which values](../testing.md#the-full-stack-under-test)). | `deploy/test/logs.sh`, `make test-stack`, `make test-web` | The check itself, which fails the run and names the log and line | [179](../adr/0179-no-log-carries-a-secret-or-a-persons-data.md) |

## People's data

| Control | Where | Test | Decision |
| --- | --- | --- | --- |
| Identity documents and bank accounts leave the API masked whoever asks, in every answer and every replay of one, but where the next row says and in a key's QR code, with `keys.manage` ([the mask, and who sees what](data.md#who-sees-it)). | `Masks`, the answers of accounts, payments and payouts | `PersonalDataTest.documentsAndAccountsLeaveMaskedWhoeverAsks`, `PersonalDataTest.aMaskShowsTheLastCharactersAtMostFourAndNeverHalf` | [180](../adr/0180-documents-and-accounts-leave-masked.md) |
| A merchant's document is whole on its withholding summary only with `personal.data.view`; the batch file for the bank, whole, only with `payout.batches.close`. | `WithholdingSummaryController`, `BatchController` | `PersonalDataTest.theWithholdingSummaryCarriesTheDocumentWholeOnlyWithItsPermission`, `PersonalDataTest.documentsAndAccountsLeaveMaskedWhoeverAsks` | [180](../adr/0180-documents-and-accounts-leave-masked.md) |
| The simulator's console shows documents and accounts masked, in its directory, its resolutions, its transfers and its bank's batches, and serves only the files its bank published. | `SimulatorViews`, `BankAdminController` | `SimulatorTest.theSimulatorShowsDocumentsAndAccountsMaskedAndServesNoFileTheBankReceived` | [180](../adr/0180-documents-and-accounts-leave-masked.md) |
| The ledger's entries and holds name a payment by the rail's identifier and a destination by its bank, never a person. | `IncomingPayment.inTheLedger`, `PayoutService` | `PersonalDataTest.theLedgerNamesNoPerson` | [180](../adr/0180-documents-and-accounts-leave-masked.md) |

## Dependencies, images and the running stack

| Control | Where | Test | Decision |
| --- | --- | --- | --- |
| A known vulnerability of high or critical severity, a license of the forbidden or restricted categories, or a secret, in what `make audit` reads, stops the CI ([what it checks](../testing.md#dependencies-licenses-secrets-and-images)). | `deploy/test/audit.sh`, the CI's audit job | The audit itself, which names each finding | [150](../adr/0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md), [182](../adr/0182-what-a-finding-breaks-and-how-an-exception-is-kept.md) |
| Every exception says why and until when, and none is past its date ([the `exceptions` check](../testing.md#dependencies-licenses-secrets-and-images)), Trivy's for the chart's and the cloud's files and the containers' among them. | `.trivyignore.yaml`, `deploy/test/scan.yaml`, `ContainersTest`, `backend/Dockerfile`, `web/Dockerfile`, `.github/dependabot.yml` | `make audit` (its `exceptions` check), `ContainersTest.everyExceptionSaysWhyAndIsReviewedByItsDate` | [182](../adr/0182-what-a-finding-breaks-and-how-an-exception-is-kept.md) |
| What the stack under test answers outside a session is scanned passively: every alert left fails the run ([the passive scan](../testing.md#the-panel)). | `deploy/test/scan.yaml`, the `stack-scan` service and its network | The scan itself, in `make test-web` and `make test-scan` | [183](../adr/0183-a-passive-scan-of-the-stack-under-test.md) |
| Every base of the images this project builds is pinned by its digest in its Dockerfile, and named alike in `compose.yaml`'s `x-base-images` ([building one](../operations/images.md#building-one)). | `backend/Dockerfile`, `web/Dockerfile`, `compose.yaml` | `make lint` (its `dockerfiles` check) | [187](../adr/0187-image-bases-pinned-by-digest-and-patched-by-a-new-base.md) |

## The security trail

| Control | Where | Test | Decision |
| --- | --- | --- | --- |
| Sign-ins and their failures, the waits they imposed, sign-outs, password changes and their failures, tokens created and revoked, invitations sent, cancelled and accepted, roles changed, members removed and decisions on adjustments are kept with who, when and from which address, in the transaction of the change; a replayed write adds nothing. | `SecurityTrailService`, table `identity.security_events` | `SecurityTrailTest`, `PasswordChangeTest` | [181](../adr/0181-security-events-are-kept-in-a-trail-that-only-grows.md), [205](../adr/0205-a-person-changes-their-own-password.md) |
| No row of the trail is changed, deleted or truncated by any service's role. | The triggers of `identity.security_events`, the grants of ledger_api | `IdentityCases` (inventory), `DatabaseRolesTest` | [181](../adr/0181-security-events-are-kept-in-a-trail-that-only-grows.md), [176](../adr/0176-each-service-connects-with-a-role-of-its-own.md) |
| Only owners and admins read their organization's trail, in person; a token never holds `security.view`. | `SecurityEventController`, `RolePermissions` | `SecurityTrailTest.onlyOwnersAndAdminsReadTheTrailInPersonAndOnlyTheirOrganizations` | [181](../adr/0181-security-events-are-kept-in-a-trail-that-only-grows.md) |
