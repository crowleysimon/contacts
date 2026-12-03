# Security policy

## Supported versions

Fixes are applied to the `main` branch. There are no maintained release branches.

## Reporting a vulnerability

Please report security issues privately through GitHub's
[security advisories](../../security/advisories/new) for this repository rather than
opening a public issue. Include the app version, device and Android version, and steps
to reproduce.

## Scope

Contacts is local-first with no accounts, no analytics, no crash SDKs, and no
`INTERNET` permission (`android:allowBackup="false"`,
`android:usesCleartextTraffic="false"`). `app/src/main/AndroidManifest.xml` declares
only `READ_CONTACTS` and `WRITE_CONTACTS`, and exports only the launcher `MainActivity`.

Areas worth scrutinising include:

- **Address-book reads & writes (`SystemContactsRepository`)**: operations against
  `ContactsContract` must enforce read-only account guards, confirm destructive
  deletes, and avoid unintended modifications across accounts.
- **External intent handoffs (`ContactIntents`)**: outgoing `ACTION_DIAL` (`tel:`),
  `ACTION_SENDTO` (`smsto:`, `mailto:`), and `ACTION_VIEW` (`geo:`) intents constructed
  from contact fields (`CALL_PHONE` is never requested).
- **Local photo rendering (`ContactAvatar`)**: `coil-compose` loads device
  `content://` photo URIs locally with no Coil network dependency or `INTERNET`
  permission.
