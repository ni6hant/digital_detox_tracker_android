# Technical Architecture

## 1. Stack
| Concern | Choice | Why |
|---|---|---|
| Language | Kotlin | First-class Android APIs, null safety, coroutines. Widgets, alarms and channels are native concerns. |
| UI | Jetpack Compose, Material 3 | Declarative, testable. |
| Widget | Jetpack Glance | Compose-style widget code; fall back to RemoteViews only for a proven gap. |
| Data | Room (relational history), DataStore (global preferences) | Migrations, transactions, Flow. |
| Async | Coroutines and Flow | Standard. |
| DI | Hilt with KSP | Common and familiar to contributors. If incompatible with the installed toolchain, use constructor injection with a small app container and record why. |
| Scheduling | AlarmManager (inexact), WorkManager as a daily safety net | See §6. |
| Time | `java.time` with an injected `Clock` | Deterministic tests; native from API 26. |
| Build | Gradle Kotlin DSL, version catalog, convention plugins | One place for versions and module config. |
| Tests | JUnit, coroutines-test, Room testing, Compose UI test, Glance testing | |

**Versions:** pick the latest mutually compatible *stable* releases the installed tooling can build, and pin them in the catalog and wrapper. As of late December 2026 Android Gradle Plugin 9.5.x and Gradle 9.x are current. AGP 9 has built-in Kotlin support, so do not copy older plugin setups blindly. Google Play has required target API 36 since 31 August 2026; Android 17 is API 37.

**Rejected:** Flutter and React Native (the widget and reminder core would still be native, plus a second ecosystem; iOS is out of scope). Kotlin Multiplatform (no second platform; a pure domain module keeps the option). Python frameworks (weak widget and background support). A backend (violates privacy).

## 2. Modules
```mermaid
graph TD
  app --> ft[feature:trackers]
  app --> fr[feature:reminders]
  app --> fa[feature:achievements]
  app --> fs[feature:settings]
  app --> pn[platform:notifications]
  app --> pw[platform:widget]
  app --> data[core:data]
  ft & fr & fa & fs --> ui[core:ui]
  ft & fr & fa & fs & pn & pw --> domain[core:domain]
  data --> domain
```

| Module | Responsibility |
|---|---|
| `core:domain` | Pure Kotlin/JVM: models, repository and port interfaces, use cases, duration calculator, reminder planner, achievement evaluator, message selector. |
| `core:data` | Room, DataStore, seeding, repository implementations. |
| `core:ui` | Theme, shared components, duration formatting from string resources. |
| `feature:*` | Screens and ViewModels. |
| `platform:notifications` | Alarm scheduling, receivers, worker, channels, posting. |
| `platform:widget` | Glance widget, content providers, refresh. |
| `app` | DI wiring, navigation, manifest. |

Do not split further without a concrete need. Feature and platform modules depend on interfaces, not on `core:data`.

## 3. Key abstractions
| Interface | Purpose |
|---|---|
| `TrackerRepository`, `ReminderPreferencesRepository`, `AchievementRepository` | Persistence boundaries |
| `ReminderScheduler`, `Notifier` | OS ports, faked in tests |
| `ScheduleStrategy` | Next occurrence for one schedule type |
| `AchievementRule` | Evaluate one rule type |
| `WidgetContentProvider` | Produce a widget's state |
| `DomainEventHandler` | "Tracker data changed": replan, evaluate, refresh |

All mutations go through use cases, which commit in one transaction and then call the handlers. Handlers are idempotent, so a crash between commit and handler is repaired at next app start.

## 4. Data model
```mermaid
erDiagram
  CATEGORY ||--o{ TRACKER : contains
  TRACKER ||--o{ STREAK : has
  CATEGORY { text id PK
    text name
    int sortOrder
    bool builtin
    bool hidden }
  TRACKER { text id PK
    text categoryId FK
    text name
    int sortOrder
    bool builtin
    bool hidden
    bool countsAsVideo }
  STREAK { text id PK
    text trackerId FK
    long startUtc
    long endUtc
    text startZone
    text endReason
    text activeKey UK }
  REMINDER_RULE { text scopeType PK
    text scopeId PK
    text mode
    int payloadVersion
    text payload
    long pausedUntil }
  ACHIEVEMENT_UNLOCK { text achievementId PK
    text scopeId PK
    long unlockedAt
    text streakId }
  DELIVERY_LOG { text dedupeKey PK
    long deliveredAt
    text kind }
```
- `activeKey` equals `trackerId` while active, else null; a unique index enforces one active streak (SQLite treats nulls as distinct).
- Built-ins use stable string IDs (`social.reddit`). Seeding inserts only missing IDs and never overwrites user edits.
- Built-in names resolve from resources unless the user renames them.
- Export Room schemas and commit them. Never use destructive migration fallback.
- Global settings (master, kind switches, quiet hours, cap, summary time, pause-all, lock-screen names, default rule) live in DataStore.
- Undo restores a snapshot of the affected rows in one transaction.

There is no network API and there are no external integrations.

## 5. Domain logic
**Duration:** SRS §4, one function, shared by app, widget and notifications.

**Planner:** `plan(snapshot, preferences, log, now, zone) -> List<PlannedNotification>`, pure and deterministic:
1. Drop silenced trackers; resolve effective rules.
2. Generate due and next candidates via strategies.
3. Remove delivered identities.
4. Apply pause and quiet hours.
5. Merge within 15 minutes.
6. Apply the daily maximum and priority.
7. Return what to post now and the next wake time.

"Every N" and milestones anchor on the streak start; daily, weekly and monthly use local wall-clock time.

## 6. Reminder execution
```mermaid
sequenceDiagram
  participant T as Trigger (alarm, boot, time change, data change)
  participant C as Coordinator
  participant P as Planner
  participant OS as Android
  T->>C: reconcile()
  C->>P: plan(state, now)
  P-->>C: due + next wake
  C->>OS: post due, record identity
  C->>OS: replace the single next alarm
```
- **One pending alarm**, not one per tracker: no alarm-limit problems and no stale schedules.
- `setWindow` or `setAndAllowWhileIdle`; **no exact-alarm permission**. A few minutes of drift does not matter for encouragement.
- Triggers: `BOOT_COMPLETED`, `TIME_SET`, `TIMEZONE_CHANGED`, `MY_PACKAGE_REPLACED`, app start, data or preference change.
- `reconcile()` is serialised with a mutex.
- Limits: force-stop cancels alarms until the app is next opened; some manufacturers restrict background work. Explain this in an in-app "Reminders not arriving?" page.

## 7. Widget
- State comes from `LatestVideoStreakProvider` (max start among eligible active streaks).
- Responsive sizes via Glance.
- Refresh on every data change; `updatePeriodMillis` of 30 minutes as baseline. No per-minute updates, which is why the widget omits minutes.

## 8. Security
No network permission. Libraries can merge permissions into the manifest, so a build check inspects the **merged** release manifest against an allowlist (notifications, boot completed, plus what WorkManager needs such as wake lock). Remove unneeded merged permissions with `tools:node="remove"`. Backup disabled; receivers not exported unless the system requires it; immutable PendingIntents; R8 enabled for release.

## 9. Deployment
- Local APK built by `build-release.bat`. Signing values come from an untracked `keystore.properties`. The keystore stays outside the repository and the owner must back it up, or updates cannot be installed over earlier releases.
- Debug builds use `applicationIdSuffix ".debug"` so testing never overwrites or uninstalls the owner's real data.
- Assumed package: `org.digitaldetox.tracker`. Confirm before the first public release; it cannot change afterwards.
- Developer verification (see README) affects public distribution in some regions; ADB installs are unaffected.

## 10. Trade-offs
| Decision | Gain | Cost |
|---|---|---|
| Inexact alarms | No special permission, less battery | Approximate delivery |
| Single-alarm reconcile | Simple, self-healing | Planner must be correct; test heavily |
| No backup | Strong privacy | Data lost with the phone |
| Multi-module | Clear boundaries | Longer initial setup |
| Rules stored as versioned payload | Easy to add schedule types | Needs tolerant decoding (unknown type becomes Inherit, data preserved) |

Scalability is not a concern at this size (tens of trackers, thousands of history rows).
