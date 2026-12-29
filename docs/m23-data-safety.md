# M29 Google Play Data Safety worksheet

Checked against the current Google Play definitions and the code-18 production candidate on September 2, 2026, and
the authorized network-administrator response on August 11, 2026. This is a conservative
implementation worksheet, not the final owner declaration. Reconcile it with the exact signed candidate and active
Console form immediately before submission.

**1.0.3 (code 22) review, prepared October 29, 2026:** the release adds reads of `https://24seven.fm/station-feeds.json`
and the stations' public smiley catalogue and images, and a smiley picker. None sends listener data, identifiers or
account data off the device, and none adds collection, sharing or an SDK. No change to the declaration is expected;
the owner confirms this against the signed candidate and the active Console form before submission.

## 1.0.4 (code 24) review — December 29, 2026

From the source, before the signed bundle: no new kind of data leaves the device and there is no new recipient. The mention
monitor asks the station about every ten minutes whether the saved session is still valid, using the existing session
cookie and station origin. Downloaded pictures are no longer written to disk. `RECEIVE_BOOT_COMPLETED` and `WAKE_LOCK` are
declared; neither gives access to user data. The differences listed below for 1.0.3 are unchanged.

## 1.0.3 (code 22) reconciliation — November 24, 2026

Checked against the signed 1.0.3 (22) bundle built from `main` at `be6db5e` (SHA-256 `d65a0cc1…`) and the
declaration shown on the app's Google Play listing that day.

**What 1.0.3 changes.** Nothing that adds a kind of data sent off the device.

- The permissions in the signed bundle are identical to those in the 1.0.2 (21) bundle, and the source manifest did not
  change between `v1.0.2` and `be6db5e` (then tagged `v1.0.3`).
- One dependency was added, `io.coil-kt.coil3:coil-gif` 3.4.0, which decodes animated images on the device. No
  advertising, analytics, crash-reporting, tracking, billing or social-login SDK was added.
- New or changed requests: `https://24seven.fm/station-feeds.json` and each station's `now-playing.php` (public reads;
  the registry request carries only an `Accept` header and the app's fixed user agent, and the app installs no global
  cookie handler), the station smiley catalogue and images, the favorites list with its page and requestable
  parameters, the signed-in album page read before a move or removal of a ranked favorite, and the station's
  two-step removal form. The favorites requests go to the same station, in the member's own session, and are the
  same kind of action 1.0.2 already sent.
- A credential-free probe that discarded every body reached `station-feeds.json` and, on all five stations,
  `now-playing.php`, the smiley catalogue and the Favorites page over HTTPS with a verified certificate. The only
  redirects were from the `www` host to the bare host, over HTTPS. All 51 addresses in the registry are HTTPS.
  Cleartext traffic remains disabled for every host.

**The declaration on the listing.** Collected: Personal info (User IDs); App activity (In-app search history, Other
actions); Messages (Other in-app messages). No data shared with third parties. Data is encrypted in transit. Users can
request that data be deleted.

**Differences found.** None of these was introduced by 1.0.3; each already applies to the published 1.0.2.

| Difference | Fact | Open decision for the owner |
| --- | --- | --- |
| Edit profile has no row in this worksheet and no matching type on the listing | Since 1.0.2 a signed-in member can send their real name, location, country, occupation, interests, website, signature and about text to their station, after an explicit Save. `PRIVACY.md` describes this | Whether to add Personal info (Name, and Other info or Address for the location) and App activity (Other user-generated content) to the declaration, or to rely on a user-initiated exception |
| Google Cast diagnostics | The inventory below says to declare the Cast SDK's automatic diagnostics as App activity, App interactions. The listing does not show App interactions | Whether to add App interactions, collected for analytics |
| Two inventory rows said "not in a released build" | Private messages and album rating with add-to-favorites shipped in 1.0.2. Their types (Other in-app messages, Other actions) are on the listing | None; the rows are corrected below |

No Console answer was changed in this reconciliation. Station retention facts remain as recorded on August 11, 2026.

## Scope and decision rules

- Google Play defines collection as transmitting user data from the app off the device, including transmission directly
  to a third-party server.
- Google Play defines sharing separately. On-device transfer to another app counts as sharing unless an exception applies.
  A specific user-initiated action where the user reasonably expects the transfer can qualify for the exception; document
  the reason rather than assuming it.
- Data used only on device is outside collection scope.
- Data transmitted for real-time use can be marked ephemeral only when it is kept in memory no longer than necessary to
  serve the request. Do not assume station-side processing is ephemeral without station confirmation.
- The all-data-encrypted-in-transit answer is Yes only when every collected/transmitted user-data type uses encryption.
- Apps exclusively active on Internal testing are exempt from completing the form. Closed, open, and production tracks
  are not exempt, and the disclosure covers every version distributed through Google Play.
- A deletion-mechanism badge requires a real mechanism or qualifying automatic deletion/anonymization. Local Sign out
  is not a station-account or station-content deletion mechanism.

## Exact artifact basis

- The release manifest contains no sensitive-data permission beyond Internet/network state, notifications, the
  foreground-media permissions needed for playback, and special-use foreground service access for the optional,
  user-started, visibly disclosed one-station Chat-mention monitor.
- The release dependency graph contains no advertising, crash-reporting, tracking, billing, or social-login SDK. It
  does contain Google Cast Android Sender SDK 22.3.1 and its Google Data Transport dependencies; Google's current SDK
  disclosure says Cast automatically collects encrypted, anonymous interaction diagnostics for aggregate Cast
  analytics and product improvement.
- The Player has no developer-operated server.
- Credentials, sessions, Chat, search, Favorites, request, Queue, History, and artwork paths enforce approved same-station
  HTTPS behavior. Final probes must repeat against the exact candidate.
- Cleartext traffic is disabled for every host, including the live-audio hosts. Player-added credentials, cookies,
  messages, search terms, reports, and diagnostics are never attached to stream requests.
- App-private data is excluded from Android cloud backup and device-to-device transfer.

## Implementation inventory

| Data or behavior | Transfer and local handling | Provisional Play type | Required / purpose | Sharing posture | Unresolved fact |
| --- | --- | --- | --- | --- | --- |
| Station username/account name | Sent to the selected station during sign-in/authenticated requests; display identity and session linkage are Keystore-protected locally | Personal info → User IDs | Optional; account management and app functionality | Direct station transfer may qualify for the user-initiated exception; reconcile in Console | Station retention, processors, deletion path |
| Password and CAPTCHA/security-code answer | Sent only during explicit sign-in; memory-only for the attempt and never persisted | Reconcile under account information/User IDs because the current form has no dedicated password type | Optional; account management and app functionality | Evaluate the explicit direct-station transfer against the current exception wording | Login/security log retention and processors |
| Station session cookie | Returned only to the originating station; encrypted locally until sign-out, data clear, or uninstall | User IDs or other account identifier, depending on active wording | Optional; account management and app functionality | No unrelated destination; reconcile direct-station treatment | Session/access-log retention and deletion |
| Chat message | Sent after explicit Send; loaded history is memory-only | Messages → Other in-app messages | Optional; app functionality | Evaluate the explicit station post under the user-initiated exception | Post/log retention, moderation access, deletion |
| Optional song-request message | Sent after explicit request confirmation; pending text is transient | Messages → Other in-app messages | Optional; app functionality | Evaluate the explicit station post under the user-initiated exception | Request/message retention and deletion |
| Song-request/track action | Sent once after explicit confirmation; result state is transient | App activity → Other actions | Optional; app functionality | Evaluate the explicit station action under the user-initiated exception | Action/request history retention and deletion |
| Private message (added October 2, 2026; released in 1.0.2) | Sent to the station after explicit Review and Send, once; folder lists and opened messages are fetched on request and memory-only; drafts are not saved | Messages → Other in-app messages | Optional; app functionality | Evaluate the explicit station post under the user-initiated exception | Private-message retention and deletion on the station |
| Album rating and add-to-favorites (added October 2, 2026; released in 1.0.2) | Sent once after an explicit tap (rating also needs a chosen value and confirmation); result state is transient | App activity → Other actions; reconcile whether a rating is Other user-generated content in the active form | Optional; app functionality | Evaluate the explicit station action under the user-initiated exception | Rating/favorite retention and deletion on the station |
| Edit profile (released in 1.0.2; row added November 24, 2026) | Real name, location, country, occupation, interests, website, signature, about text, newsletter choice and online-status choice are sent to the member's station once, after an explicit Save; the form is fetched on request and held in memory | Personal info → Name; location as Address or Other info; free text as App activity → Other user-generated content; reconcile with the active form | Optional; account management and app functionality | Evaluate the explicit station post under the user-initiated exception | Profile retention and deletion on the station |
| Station-library search text | Sent only when Search is explicitly used; query/results UI is transient | App activity → In-app search history | Optional; app functionality | Evaluate the direct station query under the user-initiated exception | Search/log retention and whether terms are linked to an account/IP |
| Abuse-report email handoff | Player transfers a bounded fixed-recipient draft to the chosen email app; Player does not persist it or send/read email | Personal info → Name/Email; Messages → Emails or Other in-app messages; possibly Other UGC under active wording | Optional; app functionality, security, and compliance | On-device app-to-app transfer is sharing, but the explicit Review email/send flow may qualify for the specific user-initiated exception | Email-app and receiving administration retention/processors/deletion |
| Diagnostic Copy/Share | Generated locally from a fixed allowlist; Copy uses Android clipboard and Share opens the chooser; no automatic upload or persistence | On-device processing is out of collection scope; selected external transfer must still be evaluated | Optional; support/app functionality | Explicit user-selected destination is provisionally within the user-initiated sharing exception | Confirm active Console treatment |
| Source IP/network identifier | The station/CDN necessarily receives connection-level network information; Player does not read or persist the source IP | Declare only according to actual station/CDN use, such as approximate location if inferred | Core/optional depending on request; app functionality and possibly security | Recipient and processor treatment depends on station/CDN facts | Whether IP is retained, shared, used for location/security, and deletion rule |
| Google Cast SDK diagnostics | Cast Sender SDK 22.3.1 automatically sends Google encrypted, anonymous generic discovery/session events, mobile-device information, and client Cast-app information; Google says logs contain no identifier traceable to a specific user, are retained briefly before aggregation, cannot be opted out of or deleted, and omit content metadata | App activity → App interactions is the provisional closest type; reconcile the exact active form | Automatic when the Cast SDK operates; analytics and product improvement | Google says the SDK does not transfer this data to third parties or other apps | Confirm the exact Data Safety type/purpose selections in the active Console form |
| Public playback, Queue, History, artwork, Chat, and station catalog responses | Requests leave device; returned public content is not user data supplied by this app | No additional user-data type identified | Core functionality | No additional sharing identified | Normal IP/server logging covered above |
| Favorites, request activity, and membership indicators | Existing account identifier fetches station-owned values; returned UI state is memory-only and clears on sign-out | No additional outgoing type beyond User IDs identified | Optional; app functionality | No additional sharing identified | Station-side retention is covered by account/request facts |
| App preferences and safety state | Selected/default/last station, age-screen result, Terms version, community reveal, blocked identities, mention opt-ins, and UI state remain local; date of birth is not saved | On-device processing outside collection | Core/optional; app functionality and safety | No | None for Data Safety; public/local retention remains disclosed |
| Local mention matching | Exact name matching, first-snapshot baselining, blocked filtering, and bounded SHA-256 fingerprints occur on-device; notification omits message text | On-device processing outside collection | Optional; app functionality | No additional transfer | None unless future closed-app delivery changes architecture |
| Developer-operated analytics, crash reporting, ads, tracking, location sensors, contacts, files, microphone, camera, phone, or SMS | No corresponding SDK, permission, or developer endpoint; Cast SDK diagnostics are disclosed separately above | Not collected | N/A | No | Re-audit the final candidate |

## Provisional Console posture

- **Does the app collect or share user-data types?** Yes. Declare applicable optional off-device types; do not answer No
  merely because data goes directly to stations instead of a developer backend.
- **Optional or required?** Account/community/request features are optional because public playback, Queue, and History
  work signed out. Network data needed for the user's selected request may still be required for that feature.
- **Is all collected data encrypted in transit?** Provisionally Yes for explicit user-data payloads based on the current
  source audit, but final release probes across every station/redirect are mandatory. The network security configuration
  disables cleartext for every host, and live audio carries no Player-added user payload; confirm the active form's
  treatment before saving Yes.
- **Can users request deletion?** The app can remove local protected sessions and application data. It cannot presently
  delete pre-existing station accounts, posts, request records, server logs, or sent email. Do not claim a broader
  mechanism until the station supplies one. M31 confirmed that the current Contact-only external catalog does not
  expose account creation; repeat the audit if a later account or commerce milestone adds a route.
- **Ephemeral processing:** Password/security-code, local search UI, and pending-message handling are transient inside the
  Player, but end-to-end processing is not known to be ephemeral while station retention is unknown.
- **Independent security review:** No.
- **Ads/analytics:** No ads or developer-operated analytics. Declare the Cast SDK's automatic, encrypted, anonymous
  App Activity diagnostics using the active Console wording; do not answer that the app has no analytics collection.

## Interim five-station TLS probe — July 19, 2026

A credential-free, body-discarding probe exercised 36 public/read-only entry points across all five station origins.
It covered each HTTPS root, login-challenge page, request-search page, Chat-read page, current-artwork path, Queue/History
path, Favorites entry page, Death.FM's compact Queue path, and SST's request-activity entry page as applicable. Every
request negotiated HTTPS with TLS 1.2 or newer, returned HTTP 200 at the expected station origin, and produced no
redirect or scheme downgrade. No cookie, credential, CAPTCHA response, account identifier, response body, or private
content was supplied or retained.

This strengthens the provisional transport finding but is not the final encrypted-in-transit attestation. The exact
protected candidate must still validate authenticated, server-discovered form actions and redirects without recording
secrets before the Console answer is saved.

## Authorized station fact record — August 11, 2026

An authorized network Administrator confirmed one shared policy for all five stations. The following facts are
available for the final reconciliation:

- The network collects account username, email address, and IP address for account security and network access. It
  may collect non-identifying browser, operating-system, and page-view data. Cookies maintain signed-in sessions,
  preferences, and Chat functionality; they are not used to track behavior outside the 24seven.FM network.
- Retention duration and deletion rules for successful/failed sign-ins, sessions/cookies and access logs, IP/security
  logs, search terms, Chat posts, song requests, and abuse reports are **unknown**. This is not evidence that any of
  those categories are unretained or ephemeral.
- The stated access roles are the station owner and network administrators. The operator did not identify a separate
  service provider for these categories. PayPal is used only for premium-subscription and donation payments; financial
  data is not stored directly on the station servers.
- Source-IP collection supports account security and network access. Whether IP is retained separately, linked to
  other data, or used to infer location is unknown.
- Station-side access, correction, or deletion requests for this application may be directed to `morg@24seven.fm`.
  The existing site Contact/Feedback path and network administration remain available support routes.
- The M28 email handoff is governed separately by the selected email app and the receiving administration; this
  operator response does not establish email-provider retention or deletion terms.

| Process | Recorded fact | Remaining disclosure constraint |
| --- | --- | --- |
| Sign-in, session, and access/security logs | Account data includes username, email, and IP; owner/network administrators access it | Retention/deletion detail is unknown |
| Source IP/network logs | Used for account security and network access; access roles and non-payment sharing posture are stated above | Retention, linkage, and location inference are unknown |
| Search | Network-wide access and sharing posture applies | Whether terms are logged/linked and their retention are unknown |
| Chat | Network-wide access and sharing posture applies | Post/log retention and edit/deletion behavior are unknown |
| Song requests/messages/activity | Network-wide access and sharing posture applies | Account linkage and retention/deletion behavior are unknown |
| Moderation email | Player handoff remains user-directed; receiving administration is an authorized access role | Email-app/provider retention and deletion are unknown |

## Console verification gate

1. Re-run the release dependency and merged-manifest audits against the exact protected pre-M39 candidate AAB.
2. Probe every user-data endpoint and redirect for HTTPS/TLS without recording credentials, cookies, or private content.
3. Reconcile the recorded unknown-retention and limited-sharing facts above with the public/native privacy wording;
   do not replace unknown values with assumptions.
4. Preserve M31's Contact-only boundary and repeat the account creation/deletion audit before any M57 or M58–M60
   external/account/commerce route ships.
5. Compare every active Console question with this worksheet; Console wording is authoritative.
6. Have the product owner attest to the final answers before saving or submitting them.
7. Retain only sanitized completion evidence in Git.

Official references:

- [Provide information for Google Play's Data Safety section](https://support.google.com/googleplay/android-developer/answer/10787469)
- [Google Play User Data policy](https://support.google.com/googleplay/android-developer/answer/17190352)
- [Account deletion requirements](https://support.google.com/googleplay/android-developer/answer/13327111)
