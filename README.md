<div align="center">
  <img src="docs/play-store-assets/app-icon-512.png" width="128" height="128" alt="24Seven.FM Player application icon">
  <h1>24Seven.FM Player</h1>
  <p><strong>Five stations. One adaptive, fully native Android player.</strong></p>
  <p>A community-built Kotlin, Jetpack Compose, and Media3 client for the 24seven.FM internet-radio network.</p>
  <p>
    <a href="https://github.com/James-Jennison/24Seven.FM-Player/actions/workflows/android.yml"><img src="https://github.com/James-Jennison/24Seven.FM-Player/actions/workflows/android.yml/badge.svg?branch=main" alt="Android CI status"></a>
    <a href="LICENSE"><img src="https://img.shields.io/badge/license-Apache--2.0-7b52ab" alt="Apache-2.0 license"></a>
  </p>
  <p>
    <a href="https://24sevenfmplayer.com/"><strong>Player site</strong></a> ·
    <a href="https://play.google.com/store/apps/details?id=com.codeframe78.twentyfourseven.player"><strong>Get it on Google Play</strong></a> ·
    <a href="https://24sevenfmplayer.com/product-testing/"><strong>Test the Player</strong></a> ·
    <a href="https://24sevenfmplayer.com/privacy/"><strong>Privacy</strong></a> ·
    <a href="https://github.com/users/codeframe78/projects/1"><strong>Build dashboard</strong></a>
  </p>
</div>

> [!NOTE]
> 24Seven.FM Player is the official Android app of the 24seven.FM internet radio network. It is developed and published by James Jennison, an early network member, with the network's approval. It is non-commercial: no ads and no paid features. The application is fully native and does not use a WebView.

## At a glance

| Platform | Station integrations | Supported runtime | Current target |
| :---: | :---: | :---: | :---: |
| Native Android | **5 certified** | Android 8.0+ | Android 16 / API 36 |

| 1980s.FM | Adagio.FM | Death.FM | Entranced.FM | StreamingSoundtracks.com |
| :---: | :---: | :---: | :---: | :---: |
| Soundtracks | 1980s | Classical | Extreme metal | Trance |

The [Player site](https://24sevenfmplayer.com/) introduces the product and its five stations, and hosts the public [privacy notice](https://24sevenfmplayer.com/privacy/). Architecture, validation evidence, milestone history, and release records are kept in this repository under [docs](docs).

## Release status

| Version | Version code | Google Play state | Source tag |
| --- | :---: | --- | --- |
| [1.0.0](docs/releases/1.0.0.md) | 18 | Published to Production, United States only | `v1.0.0` |
| [1.0.1](docs/releases/1.0.1.md) | 19 | Published to Production on October 8, 2026 | `v1.0.1` |
| [1.0.2](docs/releases/1.0.2.md) | 21 | Published to Production on October 29, 2026 | `v1.0.2` |
| [1.0.3](docs/releases/1.0.3.md) | 23 | Published to Production on December 4, 2026; replaced by 1.0.4 | `v1.0.3` |
| [1.0.4](docs/releases/1.0.4.md) | 24 | Published to Production on December 31, 2026 | `v1.0.4` |
| [1.0.5](docs/releases/1.0.5.md) | 25 | Built, not signed | not yet tagged |

Version 1.0.1 is an onboarding-contrast maintenance update. Its candidate passed 203 unit tests, lint, and 75 connected
tests on the Android 16 Razr. Gates, evidence, and the controlled first-launch plan are recorded in the
[production release readiness record](docs/PRODUCTION_RELEASE_READINESS.md).

Version 1.0.2 is the station-features and Player redesign update: station sign-in, chat, requests, favourites,
private messages, member profiles and news, a branded launch screen, the station-as-hero Player, swipe-to-switch, a
home-screen widget, a Quick Settings tile, station shortcuts, and a grouped More tab. Its scope and release gates are in
the [1.0.2 release notes](docs/releases/1.0.2.md).

## Alpha status

The milestone narrative below predates the production release and is retained for roadmap traceability.

The canonical roadmap now runs from **M01 through M60**. **M01–M28 and M31–M35 are complete**, preserving 33 verified achievements. The active Alpha-readiness program is **M29–M35** with two gates still open; authorized closed-app community delivery is **M36–M38**; candidate delivery and publication are **M39–M41**.

> [!IMPORTANT]
> **Current focus:** close M29–M35 without weakening external approval, security, accessibility, signing, or request-integrity gates. A user-started one-station foreground Chat monitor is authorized as a local interim delivery mode; M36–M38 remain the server-event-source path, and M41 requires explicit publication authorization.

<details>
<summary><strong>Explore the current Alpha capability and validation summary</strong></summary>

The current Alpha provides a responsive native player, service-owned Media3 playback and Sleep Timer, Android-managed audio-output selection, five-station navigation, device-local startup preferences, live metadata and artwork, Queue/History, five isolated station accounts with Android-protected sessions, Chat, song requests, Favorites, verified SST request activity, fixed-recipient Contact handoff, and user-reviewed privacy-safe diagnostics. Request availability is conservatively revalidated against fresh Queue and recent-play data before a one-shot submission, including stable indexed handling for 1,500-track Favorites lists.

Public community content remains behind the adult age screen, versioned Terms acceptance, and separate mature-content reveal. Native report actions prepare bounded, station-scoped email drafts addressed to the monitored moderation contact for user review and explicit sending; Contact Us uses the same fixed-recipient handoff. Station-scoped local block controls are implemented. M27 supplies opt-in exact-name Chat-mention detection while Chat is open; a separately enabled foreground monitor may poll one signed-in station about once a minute with a persistent Android notification and Stop action. It is not server push; reliable event delivery remains M36–M38.

The validated baseline includes 163 unit tests, debug lint and release checks, API 26–36 coverage, a 16 KB runtime, Pixel Fold and Tablet layouts, large-text and accessibility checks, network loss/recovery, physical Motorola Razr lifecycle checks, and human TalkBack plus Bluetooth keyboard/pointer acceptance on the signed Razr release. M32 adds a genuine foreign-package controller harness and focused 20/20 Razr security evidence; M33 adds fresh station/account/Queue/readiness request validation, bounded duplicate suppression, and a focused physical-Razr confirmation check; M35 adds a protected current-head signing path, exact upload-certificate verification, and local release clean/update evidence on the Razr. Evidence remains in the milestone documents linked from the [canonical roadmap](docs/ROADMAP.md).

</details>

## Project roadmap

The roadmap was renumbered into one dependency-ordered sequence on July 18, 2026. Historical documents and filenames remain available; the [migration ledger](docs/MILESTONE_MIGRATION.md) records every former identifier.

The [milestone forecast](docs/MILESTONE_FORECAST.md) separates active-work estimates from external waiting time. The
authorized Administrator has supplied M29/M30 facts and rights, which are now in local reconciliation; M36 remains the
external Alpha critical path. It intentionally gives no Alpha release date until all required triggers are resolved.

### Forecast at a glance

These ranges begin only when the named milestone dependency is satisfied; they are not promises of elapsed calendar
time. `Conditional` and `External` entries intentionally remain undated. The full trigger wording and model-routing
notes remain in [MILESTONE_FORECAST.md](docs/MILESTONE_FORECAST.md).

| Milestone | Estimate after trigger | Confidence | Next model |
| --- | --- | --- | --- |
| M29 Play declarations | 2–5 active days after candidate selection | Conditional | Sol High |
| M30 Rights | 0.5–1 active day to reconcile | High | Sol High |
| M36 Event-source authorization | 1–3 active Sol days | Conditional | Sol High |
| M37 Secure delivery | 5–10 active days | Medium | Terra High |
| M38 Delivery certification | 5–10 active days | Medium | Terra High → Sol High acceptance |
| M39 Candidate freeze | 1–2 active days | High once triggered | Sol High |
| M40 Play delivery/remediation | 3–10 calendar days | Medium | Terra High; Sol High release decisions |
| M41 Explicit Alpha publication | 0.5–1 active day | High once authorized | Sol High |

| Production milestone | Estimate after trigger | Confidence | Next model |
| --- | --- | --- | --- |
| M42 Closed-test operations | 3–5 calendar weeks | Medium | Terra Medium; Sol High checkpoints |
| M43 Production access | 1–2 calendar weeks | Medium | Sol Extra High |
| M44 Staged rollout | 1–4 calendar weeks | Medium | Sol Extra High |
| M45 Operations | Recurring monthly, quarterly, and release-triggered review | High | Terra Medium; Sol High for material policy/security |

| Future program | Estimate after trigger |
| --- | --- |
| M46 Architecture sustainability | 1–3 active weeks per approved slice |
| M47–M50 Private Messages | External repair first; then 1–3, 1–2, 1–2, and 2–4 active weeks respectively |
| M51–M54 Forum | Retired by project decision; no implementation forecast |
| M55 Cast | Deferred by product decision; no implementation forecast |
| M56–M57 Station/account research | 1–3 active weeks each |
| M58–M60 VIP/RIP commerce | 2–4 active weeks for architecture with external contract timing, then 3–6 and 2–4 active weeks |

| Phase | Milestones | State | Required outcome |
| --- | --- | :---: | --- |
| Verified product baseline | M01–M28 | ✅ Complete | Native foundation, five certified stations, API/launcher readiness, Sleep Timer, system audio output, diagnostics, local Chat mentions, and validated UGC safeguards |
| Alpha readiness | M29–M35 | 🚧 Active | Play declarations, rights, payments/account lifecycle, security, request integrity, device/accessibility, and signing |
| Community delivery | M36–M38 | ⏳ Authorization-gated | Authorized event source, secure delivery, and lifecycle/privacy certification |
| Alpha delivery | M39–M41 | ⏳ Planned | Candidate freeze, Play-delivered remediation, and explicitly authorized Alpha publication |
| Production readiness | M42–M45 | 🚧 Active | Closed-test stabilization, production access (M43 granted), controlled first launch (M44 in progress), and operations |
| Bounded future scope | M46–M60 | 🧊 Planned/deferred | Architecture sustainability, repaired Private Messages, retired Forum scope, Cast feasibility, extended station/account capabilities, and authorized native VIP/RIP commerce |

### Current progression

- **Completed:** M01–M28 and M31–M35. M31 establishes the Contact-only Play boundary and moves any future native VIP/RIP purchase and activation into M58–M60; M32 hardens controller authority, protected sessions, redirects, canonical station IDs, and build integrity; M33 binds every one-shot request to fresh station, account, Queue, readiness, and track identity; M34 accepts adaptive, assistive, and physical alternative-input evidence; M35 proves the protected upload identity, local release install/update lineage, package registration, and version-code eligibility.
- **Active:** two M29–M35 gates remain: M29 and M30. Their authorized administrator response is being reconciled;
  each milestone still has an independent acceptance gate.
- **Authorization-gated:** M36–M38 require an approved station-side event source or privacy-compatible relay before implementation.
- **Publication:** M39–M41 deliberately separate candidate freeze, Play delivery, and the final user-authorized Alpha action.
- **Production:** M43 production access is granted and M44 is in progress with 1.0.0 published and 1.0.1 in review. M42 closed-test evidence is being reconciled, and M45 operational recertification is planned.
- **Deferred/future:** Private Messages (M47–M49) are enabled on all five stations after the site owner repaired delivery, and are not yet in a released build; M50 device certification of the other four stations remains. M51–M54 are retired by project decision: the Player will not expose, retrieve, or participate in station Forums; the historical research remains retained as evidence. Google Cast is an optional deferred M55 scope, and native VIP/RIP commerce is authorization-gated across M58–M60.
- **Testing:** the Product Testing catalog now contains 35 stable test cases covering the current product, Alpha gates, release campaigns, and capability-gated future slices. PT-29–PT-31 were retired with the permanent removal of Forum scope. PT-35 is the exact-artifact M29 Play declaration/privacy/reviewer-access case; PT-36–PT-38 define the future authorized VIP/RIP purchase, activation, and lifecycle evidence.

Use these sources as the current planning authority:

- [Full M01–M60 roadmap](docs/ROADMAP.md)
- [Trigger-based milestone forecast](docs/MILESTONE_FORECAST.md)
- [Cumulative milestone time ledger](docs/MILESTONE_TIME_LEDGER.md)
- [Milestone ID migration ledger](docs/MILESTONE_MIGRATION.md)
- [Implementation and acceptance plan](docs/IMPLEMENTATION_PLAN.md)
- [Future-scope boundaries](docs/future-scope.md)
- [GitHub Project delivery dashboard](https://github.com/users/codeframe78/projects/1)

The app remains fully native and uses immutable Compose UI state, repository boundaries, and station capability flags. It includes play, pause, stop, live metadata and artwork, a persistent mini-player, signed-in favorite-track browsing/filtering, capability-aware states, and Android Keystore-backed account sessions. Remote data stays bounded to documented station interfaces and approved refresh rules.

## Screenshots

Most captures are from the physical Razr and use live station data, so track and chat content will naturally change over time. The M15 request-activity capture intentionally shows the safe signed-out state after a fresh debug install. The final accessibility and network-recovery pairs are privacy-safe API 35 emulator evidence. The Player and Queue captures show the M11 Alpha shell; Chat and Requests retain their already-working native M08–M10 content presentation. The M16 capture shows the original trusted browser directory, while M17–M21 include station-certification evidence. Screenshot filenames retain their legacy IDs so existing links do not break.

<table>
  <tr>
    <td width="36%" align="center" valign="top"><img src="docs/play-store-assets/screenshots/phone-player-live-playing.png" alt="Compact physical Razr Player with live artwork, metadata, controls, and bottom navigation" width="300"><br><strong>Compact Player</strong><br><sub>Live physical-Razr experience.</sub></td>
    <td width="64%" align="center" valign="top"><img src="docs/play-store-assets/screenshots/tablet-landscape-player.png" alt="Expanded landscape Player with navigation rail and two-pane now-playing content" width="620"><br><strong>Expanded Player</strong><br><sub>Responsive two-pane tablet layout.</sub></td>
  </tr>
</table>

<details>
<summary><strong>Open the complete validated screenshot gallery</strong></summary>

<table>
  <tr>
    <td width="50%" align="center" valign="top"><img src="docs/screenshots/player.png" alt="Adaptive native player with 24Seven.FM artwork, station carousel, and live controls" width="300"><br><strong>Adaptive Player</strong><br><sub>Live artwork, track metadata, station carousel, and playback controls.</sub></td>
    <td width="50%" align="center" valign="top"><img src="docs/screenshots/queue.png" alt="Native upcoming queue with artwork and the persistent M11 mini-player" width="300"><br><strong>Queue</strong><br><sub>Upcoming tracks alongside the persistent mini-player.</sub></td>
  </tr>
  <tr>
    <td width="50%" align="center" valign="top"><img src="docs/screenshots/chat.png" alt="Native station chat" width="300"><br><strong>Live Chat</strong><br><sub>Native station-scoped community conversation.</sub></td>
    <td width="50%" align="center" valign="top"><img src="docs/screenshots/requests.png" alt="Native station library search" width="300"><br><strong>Song Requests</strong><br><sub>Multi-field station-library search and request workflow.</sub></td>
  </tr>
  <tr>
    <td width="50%" align="center" valign="top"><img src="docs/screenshots/favorites.png" alt="Native favorite-track list with accessible green available and red unavailable stoplights" width="300"><br><strong>Favorite Tracks</strong><br><sub>Accessible request availability across large station-owned lists.</sub></td>
    <td width="50%" align="center" valign="top"><img src="docs/screenshots/vip-request-message-success.png" alt="Verified native VIP request with requester attribution and exact message in Queue" width="300"><br><strong>VIP Request Message</strong><br><sub>Verified requester attribution and message shown in Queue.</sub></td>
  </tr>
  <tr>
    <td width="50%" align="center" valign="top"><img src="docs/screenshots/accounts.png" alt="Native station accounts dashboard explaining independent protected sessions and showing the selected station account" width="300"><br><strong>Independent Accounts</strong><br><sub>Protected, separately visible sessions for each station.</sub></td>
    <td width="50%" align="center" valign="top"><img src="docs/screenshots/preferences.png" alt="Native device preferences card for resuming the last station or fixing the current station at startup" width="300"><br><strong>Startup Preferences</strong><br><sub>Device-local resume and default-station behavior.</sub></td>
  </tr>
  <tr>
    <td width="50%" align="center" valign="top"><img src="docs/screenshots/m15-request-activity.png" alt="Native SST request activity card in its explicit signed-out state" width="300"><br><strong>Request Activity</strong><br><sub>Request history, cooldown, readiness, and membership state.</sub></td>
    <td width="50%" align="center" valign="top"><img src="docs/screenshots/m16-secondary-content.png" alt="Native SST secondary-content directory with same-station browser cards and persistent player navigation" width="300"><br><strong>Trusted Station Content</strong><br><sub>Allowlisted same-station pages opened through a secure browser.</sub></td>
  </tr>
  <tr>
    <td width="50%" align="center" valign="top"><img src="docs/screenshots/m18-sst-certification.png" alt="Certified SST Player state with live title, artist, album artwork, station carousel, and all five navigation destinations" width="300"><br><strong>M17 SST Certification</strong><br><sub>Certified live Player state and complete native navigation.</sub></td>
    <td width="50%" align="center" valign="top"><img src="docs/screenshots/m19-1980s-authenticated.png" alt="Independent 1980s.FM account signed in as MorG while other visible station accounts remain signed out" width="300"><br><strong>M18 1980s.FM Certification</strong><br><sub>Verified independent 1980s.FM authentication.</sub></td>
  </tr>
  <tr>
    <td width="50%" align="center" valign="top"><img src="docs/screenshots/m20-adagio-authenticated.png" alt="Independent Adagio.FM account signed in as MorG while other visible station accounts remain signed out" width="300"><br><strong>M19 Adagio.FM Certification</strong><br><sub>Verified independent Adagio.FM authentication.</sub></td>
    <td width="50%" align="center" valign="top"><img src="docs/screenshots/m21-death-certification.png" alt="Death.FM Player with live title, artist, station artwork, station carousel, and playback controls" width="300"><br><strong>M20 Death.FM Player</strong><br><sub>Certified sparse-metadata playback and station navigation.</sub></td>
  </tr>
  <tr>
    <td width="50%" align="center" valign="top"><img src="docs/screenshots/m21-death-rip-pages.png" alt="Historical Death.FM station-page evidence from M20 before the M31 Play-compliance removal" width="300"><br><strong>Historical Death.FM Page Evidence</strong><br><sub>M20 certification evidence retained for history; the RIP purchase route is not in the current Play catalog.</sub></td>
    <td width="50%" align="center" valign="top"><img src="docs/screenshots/m21-death-authenticated.png" alt="Independent Death.FM account signed in as Morgue while other visible station accounts remain signed out" width="300"><br><strong>M20 Death.FM Authentication</strong><br><sub>Verified station-isolated Death.FM account session.</sub></td>
  </tr>
  <tr>
    <td width="50%" align="center" valign="top"><img src="docs/screenshots/m22-entranced-certification.png" alt="Entranced.FM Player with live title, artist, same-station artwork, selected station card, and playback controls" width="300"><br><strong>M21 Entranced.FM Player</strong><br><sub>Certified artwork, metadata, playback, and station selection.</sub></td>
    <td width="50%" align="center" valign="top"><img src="docs/screenshots/m22-entranced-authenticated.png" alt="Independent Entranced.FM account signed in as MorG while 1980s.FM, Adagio.FM, and Death.FM remain signed out" width="300"><br><strong>M21 Entranced.FM Authentication</strong><br><sub>Verified station-isolated Entranced.FM account session.</sub></td>
  </tr>
  <tr>
    <td width="50%" align="center" valign="top"><img src="docs/play-store-assets/screenshots/phone-player-live-playing.png" alt="Compact physical Razr Player with live Entranced.FM artwork, metadata, playback controls, and bottom navigation" width="300"><br><strong>M23 Compact Layout</strong><br><sub>Physical Razr evidence with live playback and bottom navigation.</sub></td>
    <td width="50%" align="center" valign="top"><img src="docs/play-store-assets/screenshots/tablet-landscape-player.png" alt="Expanded landscape Player with navigation rail, two-pane now-playing content, controls, and all five station cards" width="300"><br><strong>M23 Expanded Layout</strong><br><sub>Landscape two-pane Player with navigation rail and station carousel.</sub></td>
  </tr>
  <tr>
    <td width="50%" align="center" valign="top"><img src="docs/screenshots/m23-large-text-player.png" alt="Compact native Player at two-times Android text scale with reachable playback controls, growing station cards, and unclipped icon navigation" width="300"><br><strong>M23 Large-Text Player</strong><br><sub>2× text and enlarged-display compact layout with reachable controls and station details.</sub></td>
    <td width="50%" align="center" valign="top"><img src="docs/screenshots/m23-large-text-account.png" alt="Native account screen at two-times Android text scale with the station identity stacked above the signed-out status" width="300"><br><strong>M23 Large-Text Account</strong><br><sub>Account identity and status reflow instead of competing for one narrow row.</sub></td>
  </tr>
  <tr>
    <td width="50%" align="center" valign="top"><img src="docs/screenshots/m23-network-offline.png" alt="Compact Player showing that playback is waiting for network and will resume automatically while the pause action remains available" width="300"><br><strong>M23 Offline State</strong><br><sub>Clear waiting status after both live-stream variants fail without connectivity.</sub></td>
    <td width="50%" align="center" valign="top"><img src="docs/screenshots/m23-network-recovered-tablet.png" alt="Expanded Tablet Player showing Playing live after connectivity restoration without another play action" width="300"><br><strong>M23 Automatic Recovery</strong><br><sub>Expanded Player returned to live playback after validated connectivity was restored.</sub></td>
  </tr>
  <tr>
    <td width="50%" align="center" valign="top"><img src="docs/screenshots/m24-sleep-timer.png" alt="M24 Sleep Timer dialog on the physical Razr with presets and custom minute input" width="300"><br><strong>M24 Timer Setup</strong><br><sub>Accessible presets and a bounded 1–720 minute custom duration.</sub></td>
    <td width="50%" align="center" valign="top"><img src="docs/screenshots/m24-sleep-timer-active.png" alt="M24 active Sleep Timer on the physical Razr during live playback with countdown, adjust, cancel, and stop controls" width="300"><br><strong>M24 Active Countdown</strong><br><sub>Service-published remaining time during live playback.</sub></td>
  </tr>
  <tr>
    <td colspan="2" align="center" valign="top"><img src="docs/screenshots/m25-audio-output-chooser.png" alt="Motorola Razr Android audio-output chooser with the JBL speaker connected while the Player reports the same active route" width="420"><br><strong>M25 Audio-Output Handoff</strong><br><sub>Android System UI and the native Player agree on the active Bluetooth route.</sub></td>
  </tr>
</table>

</details>

Audio stream addresses come from station-provided playlists and remain subject to device verification. Remote interfaces are added only after source verification and permission review. See the milestone research and validation documents under [docs](docs) for authorization, protocol evidence, limits, and device results.

Native Private Messages (M47–M49) are enabled on all five stations and are not yet in a released build. See [docs/future-scope.md](docs/future-scope.md).

Alpha testers and distributors should read [the privacy notice](PRIVACY.md), [Alpha testing guide](docs/alpha-testing.md), [Alpha release notes](docs/releases/0.1.0-alpha01.md), [1.0.0](docs/releases/1.0.0.md) and [1.0.1](docs/releases/1.0.1.md) release notes, [Play Console checklist](docs/play-console-checklist.md), and [M23 signing handoff](docs/m23-alpha-readiness.md). Development debug APKs are not intended for external distribution.

## Building

Open the repository in a current Android Studio release with JDK 17. The project targets and compiles against Android 16 (API 36), and is currently validated on the primary Motorola Razr 2023 running Android 16. It supports Android 8.0 (API 26) and newer.

From the Linux workstation, validate the project with:

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
```

For an Ubuntu Codex CLI and Android Studio workstation, install the pinned
project toolchain, both API 35/API 36 emulators, and persistent `ANDROID_HOME`
configuration with:

```bash
bash scripts/bootstrap-ubuntu.sh --accept-licenses
```

The script also installs the ChatGPT Codex CLI. Authenticate afterward with
`codex login`, or use `codex login --device-auth` on a headless host. See the
[Ubuntu development setup](docs/ubuntu-cli-setup.md) for installed components,
options, security boundaries, and verification commands.

See [CONTRIBUTING.md](CONTRIBUTING.md) before contributing.
