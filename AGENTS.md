# AGENTS.md

## What this is

Single-module Android app (`:app`) — a rebranded fork of [doesthings/FreeFCC](https://github.com/doesthings/FreeFCC)
(`com.dronepeak.app`). It talks DJI's DUML binary protocol to a controller-local proxy over loopback TCP, reads the
radio's live link mode from the wireless-link service over an abstract Unix datagram socket, and applies a CE/FCC
region change to the aircraft. Compose UI, TOTP activation gate, Turkish default with English available.

All app code lives in `app/src/main/java/com/dronepeak/app/`. ~26 files, ~5.8k lines. There is no `src/main/kotlin`,
no multi-module split, and no code generation.

## Current design baseline

The 2026-12-18 merge makes the hardware core line-for-line identical to upstream FreeFCC v1.6.3
(`c1fe668b92f80d853d5f32e047296e1691590237`), per the user's explicit request. Core files differ from upstream only
in the package rename plus the documented 4G strip in `FccViewModel.kt` and `DumlTransport.kt` (pure deletion —
upstream v1.6.3 kept a read-only 4G link check, removed here per the 4G-removal mandate). The DronePeak identity
layer (branding, TOTP activation gate, floating shortcut, drone model page, TR/EN i18n, update coordinator) is
excluded from comparison. Run `python3 tools/verify_upstream.py` to verify the pinned hardware baseline; see
`DESIGN_REFRESH.md` for the accepted exceptions and local visual QA workflow.

## Commands

```bash
./gradlew assembleDebug            # debug APK
./gradlew testDebugUnitTest        # what CI runs
./gradlew test                     # unit tests, all variants
./gradlew :app:testDebugUnitTest --tests 'com.dronepeak.app.HardwareLockTest'   # one test class
./gradlew :app:lintDebug            # full lint report (HTML)
./gradlew assembleRelease testDebugUnitTest                                     # what release.yml runs
```

- **Lint exists but no task is declared and CI never calls one.** `assembleRelease` implicitly runs AGP's
  `lintVitalRelease` (fatal-issues-only; currently "No issues found"). `:app:lintDebug` is available for the full
  report: ~20 warnings, 0 errors — obsolete Gradle deps, `ObsoleteSdkInt` (several `>= O` checks are dead because
  `minSdk = 29`), unused resources, missing data-extraction rules. Do not claim lint is clean; check the report.
- Needs **JDK 17** + **Android SDK 35**. `local.properties` is gitignored *and absent on this machine*, so Gradle
  resolves the SDK from `ANDROID_HOME`. Create `local.properties` if the SDK is not on the env.
- `keystore.properties` and `release.jks` exist locally and are gitignored. Never stage them.
- Without `keystore.properties`, `assembleRelease` **silently produces an unsigned APK** — `signingConfig = null`
  rather than a failure (`app/build.gradle.kts`). Check the output before shipping a local release build.
- `-PdronePeakRepo=owner/repo` overrides the release repo baked into `BuildConfig.DRONEPEAK_REPO`.

## Ignore these when searching

- **`.agents/`** — 388 of 440 tracked files. A generic multi-harness agent bundle (122 rules, 94 workflows,
  68 agents, 48 skills) covering Angular, C++, Rust, Flutter. Essentially nothing Kotlin/Android-specific, and
  nothing in the repo loads it — there is no `CLAUDE.md` and no hook references it. Do not grep it and do not
  treat it as project guidance.
- **`.kilo/worktrees/octagonal-height/`** — a full second checkout of this repo at the same commit, registered with
  `git worktree list` and hidden only by `.git/info/exclude` (local-only, *not* in `.gitignore`). Glob and grep will
  happily return stale duplicates. Exclude it explicitly.
- **`fcc/`** — untracked sideloading helper APKs for DJI controllers, not source.
- **`scratch/FccViewModel_diff.txt`** — a one-off merge artifact.

## Architecture

### `HardwareLock` is the central invariant

`HardwareLock.kt` is a process-wide singleton guarding **every** controller- and aircraft-facing DUML write.
`FccViewModel` (UI-triggered) and `FccKeepaliveService` (2-second re-apply loop) are separate Android components with
no shared instance, so this singleton is their only coordination.

- Any new hardware operation must successfully call `beginHardwareOp()` and call `endHardwareOp()` in a `finally`.
- Never unlock on behalf of another operation: return immediately when acquisition fails; only the acquiring operation may call `end()`.
- That invariant rests on call discipline, not the token check, for ViewModel paths: the tokenless `end()`
  (HardwareLock.kt:74) releases whatever operation currently holds the lock, despite its KDoc claiming otherwise
  (upstream defect kept for parity). Failed acquisitions return before their `try/finally`, so they never reach `end()`.
- `setLed` is the deliberate exception: it targets port 40007 while keepalive targets 40009, so it does not take
  the lock. Its KDoc explains why. Preserve that reasoning if you touch it.
- Upstream busy paths log contention. The Control page renders `isHardwareBusy` directly next to disabled controls,
  so keepalive contention remains visible in place. Keep that visible reason when changing the UI.

### Protocol layer

- Frames are built from JSON in `app/src/main/assets/profiles/*.json` by `Profiles` + `DumlBuilder`. Adding a command
  means adding a profile JSON, not writing Kotlin. Profile JSONs ship inside the APK — upstream removed the
  on-device profile-update feature in v1.6.3, so there is no `filesDir` overlay and no profile downloader.
- **One frame per TCP connection** (open → write → read ACK → close) matches the DJI proxy contract. Reusing a
  connection for multiple frames breaks it. Do not "optimise" `sendFrames` into a batch.
- `DumlTransport` scans ports 40009, 40007, 8901-8904 and caches the winner. 40009 is FCC/CE/device-info, 40007 is
  LED. The wireless-link service is not TCP at all — `WlmProbe` queries it on the abstract socket `/duss/mb/0xe07`
  (read-only, best-effort; unknown or missing endpoints report `LinkMode.UNKNOWN`, never a guess).
- `DumlBuilder.validateResponse` (CRC-8, CRC-16, length, sequence, reversed routing, cmd set/id, response bit) is
  unit-tested and called from `findResponse`, which `classifyAck` uses to classify every written frame's reply
  (`AckStatus`: OK / rejected / unmatched / no reply / write failed). Region applies go through `RegionApplier` →
  `ApplyPolicy`, which reports an honest verdict: `VERIFIED` needs a region readback matching the requested
  descriptor; frames written without a matching readback are `SENT` (the normal success, what v1.5.x called
  "FCC enabled"); a readback of the other region is `MISMATCH`. Do not let copy claim more than the verdict says.
- 4G activation is **removed entirely** (frames, profile, model list, UI, unix-socket write path). The read-only
  link-mode rows that upstream's diagnostic report keeps (`WlmProbe`, `ApplyPolicy.describeLinkMode`) are
  core-verbatim reporting, not an activation feature. Never render link mode as user-controllable.

### State and tone

`AppState` is one flat data class behind a `MutableStateFlow`; the UI reads `viewModel.state` and mutates only via
ViewModel functions.

- **Never let the UI decide colour by matching user-facing text.** Upstream has no severity field.
  Operation and log prose are neutral; color comes only from explicit state such as `isConnected` and `isFccEnabled`.
  `TextCatalog.operationMessage` translates upstream prose for display and does not classify outcomes.
- `busyProgress` is shared by connect and FCC/CE apply. It is not per-operation.

### i18n

UI labels go through `TextCatalog.UiText`, with complete TR and EN tables. Upstream operation prose is kept
unchanged in the hardware ViewModel and translated only for display by `TextCatalog.operationMessage`. Adding a field to
`UiText` requires filling in **both** `tr` and `en` — the compiler enforces the constructor arity, so a missing
table is a build error rather than a runtime blank. The only inline `if (language == AppLanguage.TR)` cases left are
inside `FccViewModel`, where building the string needs the current language at call time.

### UI

`MainActivity.kt` is one file, four pager pages (Control / Info / Log / Update).

- **Screen targets:** RC 2 is a 5.5" 1920x1080 landscape panel; RC Pro 2 has a rotatable **7"** display (not 11").
  Android density is vendor-configured: physical ppi is not a reliable dp conversion. Local QA covers 768x432dp,
  432x768dp, 960x540dp and 540x960dp, plus a larger representative window. The root uses a rail from 600dp width;
  Control uses two columns when its remaining width is at least 540dp. Short landscape windows use 560dp/460dp thresholds and one row of tools. All main controls stay reachable without scrolling;
  secondary feedback can scroll in its own bounded area.
- Design rules, applied deliberately (all tokens live in `DesignTokens.kt`, object `DP`): flat tonal surfaces
  (Night → Surface → Raised), 1dp hairline borders, two corner radii (16dp containers, 12dp controls), **no gradients
  and no glow**, colour only ever spent on meaning (mint = FCC, sky = link, amber = update, coral = error/destructive),
  sentence-case micro-labels, monospace for technical values, no emoji. Icons are the `Icons.Rounded` set.
  Buttons come in three tiers sharing one geometry (56dp pill, 28dp corners, icon + 10dp + label): primary (filled with
  the meaning colour, icon in a dark circular badge), secondary (tonal, no border, icon carries the colour) and
  destructive (Danger outline only).
  Use `Action(... outlined = true)` for secondary; passing `Danger` makes it destructive. Do not reintroduce translucent tinted
  containers or gradient-filled buttons, and do not hard-code colours outside `DP`.
- A disabled control must say why. `Controls` and `AircraftPanel` render busy/link reasons directly from state.
  Keepalive holds the lock for a few hundred milliseconds every two seconds, so blocked controls are a common state,
  not an edge case. LED actions remain available during FCC contention because they target a separate port.
- **Aircraft picture is a manual, presentation-only choice** (`DroneModels.kt`, picked on the Info page, stored under the
  `drone_model` pref). The app does not detect the model — a full factory serial has no model code — and the caption
  stays "illustrative". Never feed it into `FccViewModel`/`HardwareLock`, and never claim a connected model. Product
  photos have white backgrounds, so they render on a white stage. Drawable names must be lowercase, digits and `_`
  only, or `mergeDebugResources` fails the whole build.
- Minimum touch target 48dp; primary actions 56dp. The controller is held one-handed, often gloved.

## Testing constraints

- JVM unit tests only. `testImplementation` is `junit:junit:4.13.2` and nothing else — **no Robolectric, no
  `androidTest/`, no instrumented tests, no emulator config in CI.** A test touching `Context`, `BuildConfig`,
  `JSONObject`, or any other Android type will not compile. Keep new tests on pure logic; extract it into an
  `internal object` if it currently lives in the ViewModel (see `SerialParser`, `ApplyPolicy`, `WlmProbe`).
- **No hardware in CI.** DUML behaviour is only verifiable on a real RC controller. A green `./gradlew test` is not
  evidence that a protocol change works, and should not be reported as such.
- The update flow has no test seam (real `HttpURLConnection` + `DownloadManager`). Test the pure parts: APK
  metadata/zip-signature checks, ACK classification, apply policy, serial parsing, link-mode description.

## Release

Read this before cutting a tag.

1. `versionName` must equal the tag with the leading `v` stripped — `release.yml` asserts this against
   `output-metadata.json`.
2. **Bump `versionCode` in `app/build.gradle.kts` *and* the hardcoded literal in `.github/workflows/release.yml`.**
   The workflow asserts `versionCode` equals a fixed string. `README.md` and `DRONEPEAK_RELEASE.md` remind about
   both files; bumping just the Gradle file silently breaks every release at the verify step.
3. Tag format `v<versionName>`, e.g. `v1.6.3-dp.1`. Pushing the tag triggers `release.yml`, which builds a signed
   APK and publishes it as a release asset.
4. Never change `applicationId` or `namespace` away from `com.dronepeak.app`. Android will refuse to update over a
   differently-identified package and the in-app updater depends on it.
5. The release keystore must stay identical forever. Required secrets: `SIGNING_KEYSTORE_B64`,
   `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD`.

## Upstream merge

`origin` = `emrkavak/DronePeak-FCC` (source of truth and release channel).
`upstream` = `doesthings/FreeFCC` (**source level only** — never an APK source for users).

```bash
git fetch upstream --tags
git checkout main
git merge upstream/main
```

DronePeak-owned on conflict (the authoritative set is `DRONEPEAK_OWNED` in `tools/verify_upstream.py`):
`app/build.gradle.kts` (namespace/applicationId), `MainActivity.kt`, `TextCatalog.kt`, `DesignTokens.kt`,
`UpdateChecker.kt` + `UpdateDiagnostics.kt` + install coordinator/receiver, the TOTP gate files
(`Totp.kt`, `ActivationManager.kt`, `ActivationScreen.kt`, `ActivationGateReceiver.kt`), the floating shortcut
files, `DronePeakApp.kt`, `DroneModels.kt`, `res/drawable/dronepeak_icon.png`, `AndroidManifest.xml` (label +
gate wiring), `.github/workflows/release.yml`. Profile JSON merges clean normally.
`FccViewModel.kt` and `DumlTransport.kt` are core but carry the documented 4G strip — resolve them from upstream
and re-apply the strip, keeping it pure deletion.

**Activation gate rule for every future merge:** the core `BootReceiver` is upstream-verbatim and ungated, and it
must stay **unregistered** in the manifest. The DronePeak-owned `ActivationGateReceiver` is the registered
BOOT_COMPLETED / MY_PACKAGE_REPLACED receiver; it checks `ActivationManager.isActivated` before restarting the
keepalive. Re-registering the core `BootReceiver` (directly or by taking upstream's manifest block) silently
bypasses the activation gate and lets hardware run before TOTP activation. Never "fix" the unregistered receiver.

APK updates come from DronePeak releases (`BuildConfig.DRONEPEAK_REPO`). Upstream v1.6.3 removed the on-device
profile-update feature; profile JSONs ship inside the APK and change only through a full app update. There is no
`UPSTREAM_REPO` profile adapter — do not reintroduce one.

### Behaviours a past merge dropped — check these after every merge

The 2026-09-09 integration of upstream v1.5.5 silently lost four things, all of which showed up as "the button
doesn't work". The 2026-12-18 v1.6.3 merge verified all three survivors present *and called*; the fourth is gone
with the 4G feature:

| Behaviour | Where it lives now |
| --- | --- |
| Active serial query before the passive listen (`probeSerialActive` then `probeSerial`, 8s not 2s) | `FccViewModel.probeSerial` + `getOrProbeSerial` |
| Manual aircraft serial entry, highest priority in resolution | `InfoPage` → `ManualSerial`, `setManualSerial` |
| `isProbingSerial` state so a scan can show progress | `AppState` |

`DumlTransport.probeSerialActive()` still exists but had **zero callers** after the 2026-09-09 merge — a function
that is present is not a function that is wired up. After merging upstream, confirm each row above is still
*called*.

`tools/verify_upstream.py` now enforces full-file parity (including KDoc) against the pinned upstream commit, so
upstream comments that record protocol or hardware reasoning cannot silently drift in core files — any edit fails
the script. It also fails if `4g.json` reappears or a profile has no upstream counterpart.

## Scope guardrail

`NO_REMOTE_ID.md` is a hard product constraint: **Remote ID disabling is out of scope and will not be added.** Do not
add it, stub it, or propose it. FCC/CE region switching, keepalive, LED control, device info and diagnostics are in
scope. The 4G activation feature is removed and stays removed — do not reintroduce it from an upstream merge.

## Conventions

- Branches: `feat/…`, `fix/…`, `release/…`, merged into `main` by PR (see `git log --merges`).
- Commits: Conventional Commits — `feat:`, `fix:`, `chore:`, `ci:`, `docs:`.
- Comment style is unusually deliberate: classes and non-obvious branches carry KDoc explaining the *protocol or
  hardware reasoning*, often citing an observed timing or a real failure. Comments that merely restate the code do
  not exist here. Match that when editing — and do not delete a comment that records why something is the way it is.
- If docs and code disagree, the code is the source of truth. `README.md`, `DRONEPEAK_RELEASE.md` and
  `NO_REMOTE_ID.md` have all drifted from behaviour at least once.
