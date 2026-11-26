# Architecture decision records

Each record states the context, the options considered, the decision and its consequences, in the
short MADR format. Records are never rewritten: a changed decision gets a new record that
supersedes the old one.

| No. | Decision | Status |
| --- | --- | --- |
| [1](0001-one-repository-three-services.md) | One repository, three Java services and a separate panel | Accepted |
| [2](0002-module-boundaries.md) | Module boundaries: Maven modules now, architecture tests on top | Accepted |
| [3](0003-virtual-threads.md) | Virtual threads for request handling | Accepted |
| [4](0004-panel-session-same-origin-cookie.md) | Panel sessions: a same-origin cookie, not tokens in the browser | Accepted |
| [5](0005-identifiers.md) | Identifiers: UUID version 7, assigned by the application | Accepted |
| [6](0006-plain-sql-migrations.md) | Database migrations in plain SQL, run by the API at start-up | Accepted |
| [7](0007-api-errors-problem-types.md) | API errors as RFC 9457 problems with documented types | Accepted |
| [8](0008-active-organization.md) | One active organization per request, chosen by header | Accepted |
| [9](0009-telemetry.md) | Telemetry with Spring Boot's OpenTelemetry support | Accepted |
| [10](0010-container-images.md) | Container images: pinned slim bases, layered builds | Accepted |
| [11](0011-panel-stack.md) | Panel stack: React, Tailwind CSS with Radix, TanStack Query, i18next | Accepted |
| [12](0012-demo-data.md) | Synthetic demo data loaded by an idempotent SQL script | Accepted |
