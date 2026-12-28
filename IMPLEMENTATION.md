# Implementation Plan

Sequential milestones. A milestone is done only when its criteria are verified, `.agent/STATE.md` is updated and a commit exists. IDs refer to [SRS.md](SRS.md).

## M0. Environment and skeleton
- **Objective:** a modular empty app running on the phone.
- **Scope:** inspect folder, batch file, JDK, SDK, Gradle, `adb devices`; wrapper, version catalog, convention plugins, modules, lint, `.gitignore`, LICENSE; minimal launcher.
- **Prerequisites:** authorised phone; network access for dependencies (or a warm cache).
- **Files:** `settings.gradle.kts`, `build-logic/`, `gradle/libs.versions.toml`, module build files.
- **Depends on:** nothing.
- **Tests:** `assembleDebug`, `test`, `lint`, install and launch.
- **Done:** app opens on the phone; `core:domain` has no Android plugin; merged debug manifest has no `INTERNET`.

## M1. Domain foundation (FR-012, FR-013, FR-016)
- **Objective:** models, `Clock`, duration calculator, streak use cases.
- **Scope:** pure Kotlin and repository interfaces.
- **Prerequisites:** M0.
- **Files:** `core/domain`.
- **Depends on:** M0.
- **Tests:** all §4 vectors, DST both directions, leap years, backwards clock, reset and correction edge cases.
- **Done:** tests pass; coverage at least 90%.

## M2. Persistence (FR-001, FR-004, NFR-009)
- **Objective:** durable data and seeding.
- **Scope:** Room, DataStore, repositories, seeds, exported schema, backup disabled.
- **Prerequisites:** M1 interfaces.
- **Files:** `core/data`.
- **Depends on:** M1.
- **Tests:** instrumented DAO and transaction tests, one-active-streak constraint, idempotent seeding.
- **Done:** tests pass on the phone.

## M3. Tracker UI (FR-002, FR-003, FR-010 to FR-017)
- **Objective:** usable manual tracker.
- **Scope:** home grouped by category, start/reset with date-time picker, undo, detail, category management, DI and navigation.
- **Prerequisites:** M2.
- **Files:** `core/ui`, `feature/trackers`, `feature/settings`, `app`.
- **Depends on:** M2.
- **Tests:** ViewModel tests; Compose tests for start, past-time reset, future rejection, undo.
- **Done:** workflows 1 and 2 pass on the phone and survive process death.

## M4. Reminder engine (FR-020 to FR-028, FR-030, FR-031)
- **Objective:** correct planning logic before any Android scheduling.
- **Scope:** rule model, resolution, strategies, planner, message selector and templates.
- **Prerequisites:** M1, M2.
- **Files:** `core/domain`, rule storage in `core/data`.
- **Depends on:** M2.
- **Tests:** table-driven resolution; each frequency; month-end; DST gap and overlap; quiet hours across midnight; merging; cap and overflow; dedupe; pause; wording test. Include a simulation of 400 days with all 21 trackers asserting the cap and no duplicates.
- **Done:** all pass with no Android dependencies.

## M5. Android delivery (FR-032 to FR-034)
- **Objective:** reminders arrive reliably.
- **Scope:** scheduler, receivers, worker, channels, permission flow, coordinator.
- **Prerequisites:** M4.
- **Files:** `platform/notifications`.
- **Depends on:** M3, M4.
- **Tests:** instrumented coordinator tests with fake clock; debug-only hook to fire a near-future reminder; permission denied and channel blocked; app update reschedule; reboot (ask the owner first).
- **Done:** `dumpsys alarm` shows exactly one app alarm when work is pending and none when the master switch is off; a test notification is seen on the phone.

## M6. Reminder settings UI (FR-020 to FR-029)
- **Objective:** make the core feature easy to control.
- **Scope:** global screen (master, kinds, quiet hours, cap, summary, pause, privacy); per-category and per-tracker Inherit/Custom/Off; effective-rule text; next reminder; preview; test; delivery help page.
- **Prerequisites:** M5.
- **Files:** `feature/reminders`.
- **Depends on:** M5.
- **Tests:** Compose tests for inheritance and every editor.
- **Done:** every control changes planner output as shown, verified end to end.

## M7. Achievements (FR-040 to FR-043)
- **Objective:** extensible achievements.
- **Scope:** bundled definitions, evaluator, screen, notification.
- **Prerequisites:** M2, M5.
- **Files:** `core/domain`, `core/data`, `feature/achievements`.
- **Depends on:** M5 for notifications.
- **Tests:** each rule, backdating, undo revocation, custom trackers, asset validation.
- **Done:** criteria met.

## M8. Widget (FR-050 to FR-054)
- **Objective:** the home-screen widget.
- **Scope:** provider, three responsive layouts, eligibility setting, refresh handler.
- **Prerequisites:** M3.
- **Files:** `platform/widget`.
- **Depends on:** M3 (may precede M7).
- **Tests:** provider unit tests; Glance tests; manual check of sizes, themes, reboot, empty state.
- **Done:** reset in the app updates the widget within 5 s on the phone. Ask the owner to place the widget if it cannot be done by automation.

## M9. Release and hardening (FR-060, NFR, SEC)
- **Objective:** releasable build.
- **Scope:** `build-release.bat`, signing config, R8, manifest check task, accessibility and performance passes, CONTRIBUTING.md (including extension recipes).
- **Prerequisites:** M3 to M8.
- **Files:** batch file, `keystore.properties.example`, docs.
- **Depends on:** all.
- **Tests:** run the batch file with a temporary keystore outside the repository (then delete it), including a path containing spaces and a missing-configuration failure; smoke test the minified APK. A temporary-key APK must not be installed over an existing release app.
- **Done:** every requirement has a status in the traceability matrix.

## Testing strategy
| Level | Target | Where |
|---|---|---|
| Unit | Time, planner, rules, ViewModels | JVM |
| Integration | Room, coordinator, DI | Phone |
| UI | Compose, Glance | Phone or JVM |
| End to end | Workflows 1 to 4 | Phone |
| Security | Merged manifest, dependency list, logs | Build and phone |
| Performance | Startup, alarm count | Phone |
| Regression | Full `test`, `lint`, `connectedDebugAndroidTest` | Each milestone from M2 |

No API tests: there is no API.

## Traceability
Maintain `docs/TRACEABILITY.md`: requirement ID, code, test or evidence, status (verified / unverified / not implemented / blocked / deferred).

## Final verification
Clean build; all tests; lint; release batch build; merged release manifest check; airplane-mode run; accessibility checklist; reboot and time-zone checks (with permission); traceability complete; Git tree clean with no remote.
