# Software Requirements Specification

Status labels: **[C]** confirmed by the project description, **[A]** assumption, **[R]** recommended addition, **[F]** future. [C], [A] and [R] items below are in v1 scope unless the owner removes them. [F] items are not.

## 1. Terms
- **Tracker:** one thing the user abstains from (e.g. Reddit).
- **Category:** an ordered group of trackers.
- **Streak:** a period from a start instant to a reset or stop. A tracker has at most one active streak.
- **Encouragement:** a positive notification.

## 2. Users
A single person on their own Android phone. Secondary: open-source contributors.

## 3. Functional requirements

### 3.1 Trackers and categories
| ID | Src | Requirement | Acceptance criteria |
|---|---|---|---|
| FR-001 | C | Seed the categories and trackers listed in README. | First launch shows 4 categories and 21 trackers, all "Not started". Relaunching does not duplicate them. |
| FR-002 | C | Settings allow adding categories and trackers. | A new item persists across restart and works with reminders, achievements and widget. |
| FR-003 | A | Rename and reorder any item; delete custom items; hide built-ins. | Deleting asks for confirmation and removes that item's streaks, rules and pending reminders. A hidden tracker sends nothing and is excluded from the widget; unhiding restores its data. |
| FR-004 | A | Names are trimmed, 1–40 characters, unique within their scope (case-insensitive). | Invalid input shows an inline message and is not saved. |

### 3.2 Timers
| ID | Src | Requirement | Acceptance criteria |
|---|---|---|---|
| FR-010 | C | No timer starts automatically; each is started by a button. | A fresh install has no streaks. |
| FR-011 | C | Start and Reset offer "Now" or a chosen past date and time. | Past values are accepted to minute precision. Future values are rejected. |
| FR-012 | A | Reset closes the streak at the chosen time and opens a new one at that time. A time earlier than the current start is not a reset; the app offers "Correct start time" instead. | History never contains negative or overlapping streaks. |
| FR-013 | A | "Correct start time" edits the active start without recording a reset. It cannot precede the previous streak's end unless the user confirms removing the overlapped history. | Elapsed time and reminders update immediately. |
| FR-014 | R | Reset, correction and stop can be undone. | An Undo action is available for at least 10 seconds and restores streaks and achievements exactly. |
| FR-015 | A | A tracker can be stopped, returning to "Not started". History is kept. | No recurring or milestone reminders are sent for it. |
| FR-016 | C | Elapsed time shows years, months, days, hours, minutes (rules in §4). | All §4 test vectors pass. |
| FR-017 | R | Tracker detail shows start date, longest streak and past streaks. | Values match stored history. |

### 3.3 Reminders (core feature)
| ID | Src | Requirement | Acceptance criteria |
|---|---|---|---|
| FR-020 | C | A global master switch turns all app notifications off. | With it off, nothing is posted and no reminder alarm is pending. |
| FR-021 | C | Each category and tracker is set to Inherit, Custom or Off. | Resolution follows §5.1; the screen shows the effective result ("Inherited from Social Media: every 3 days"). |
| FR-022 | C | Frequency options: off; every N hours (1–72) or N days (1–365) from streak start; daily at a time; weekly on chosen weekdays at a time; monthly on a day at a time. | Each option produces the expected next-fire time in tests. Day 29–31 uses the month's last day when shorter. |
| FR-023 | C | Milestone reminders, individually selectable: 1h, 6h, 12h, 1d, 3d, 7d, 14d, 30d, 60d, 90d, 6mo, 9mo, 1y, then yearly. | Each selected milestone fires at most once per streak. |
| FR-024 | A | Recurring, milestone, achievement and daily-summary notifications can each be switched off globally. | A disabled kind is never posted; others are unaffected. |
| FR-025 | R | Quiet hours, which may cross midnight. Default 22:00–08:00. | Events due inside them are delivered at the end, merged. |
| FR-026 | R | Daily maximum (1–20, default 3) and merging of events due within 15 minutes. | The count of reminder notifications per local day never exceeds the maximum; surplus achievements and milestones are folded into a summary (§5.2). |
| FR-027 | R | Optional daily summary at a chosen time, off by default. | One notification listing active streaks. |
| FR-028 | R | Pause all, or one scope, until a chosen date. | Delivery resumes automatically; missed recurring events are not replayed. |
| FR-029 | R | Preview a sample and send a test notification; show the next scheduled reminder per tracker. | Preview does not affect the daily maximum or logs. |
| FR-030 | C | Every message reinforces staying away. | Templates follow §5.3 and pass an automated wording test. |
| FR-031 | A | Defaults: master on, milestones on, achievements on, recurring off, summary off. | Matches a fresh install. |
| FR-032 | A | Notification permission is requested (Android 13+) when the first timer is started, with an explanation. | Denial leaves the app fully usable and shows a non-blocking "Enable in system settings" banner. |
| FR-033 | A | Reminders survive restart, app update and time or time-zone change. | After reboot and first unlock they are rescheduled; no duplicates; at most one catch-up summary. |
| FR-034 | R | Separate Android notification channels for each kind. | Each is adjustable in system settings; the app shows when a channel is blocked. |

### 3.4 Achievements
| ID | Src | Requirement | Acceptance criteria |
|---|---|---|---|
| FR-040 | C | Provide achievements. | An achievements screen shows locked and unlocked items with criteria. |
| FR-041 | C | Definitions are data-driven and expandable. | Adding an entry using an existing rule type needs no code change beyond data and strings. |
| FR-042 | A | Initial set: first timer started; 1, 7, 30, 90, 180, 365 days on any tracker; every visible tracker in a category at 7 and 30 days; 5 trackers active at once; restarting a tracker after a reset. | Unit tests cover each rule. |
| FR-043 | A | Unlocks are evaluated from elapsed time (app open, data change, reminder run), including backdated starts. Resets do not remove unlocks. Undo or start-time correction revokes unlocks that are no longer justified. | No duplicate unlocks. Backdating 1 year unlocks all applicable items with at most one combined notification. |

### 3.5 Widget
| ID | Src | Requirement | Acceptance criteria |
|---|---|---|---|
| FR-050 | C | A home-screen widget shows the latest timer for digital video entertainment: time since the **most recent** start or reset among eligible active trackers, with the tracker name. | Resetting any eligible tracker updates the widget within 5 seconds. |
| FR-051 | A | Eligibility is a per-tracker "Counts as video" setting. Default on: YouTube, Twitch, all Short Form Video and Other Digital Entertainment. Default off: Twitter, Reddit, LinkedIn, Video Games. | Changing the setting updates the widget. |
| FR-052 | C | The widget is extensive and resizable. Small: duration. Medium: adds tracker name and "since" date. Large: adds the next most recently reset eligible trackers. | All sizes are legible in light and dark themes without clipping. |
| FR-053 | A | Widget duration omits minutes; under 1 hour it says "Less than an hour". | Displayed value is no more than 30 minutes stale when the OS is not restricting the app. |
| FR-054 | A | No active eligible tracker shows "Start a timer". Tapping the widget opens the app. The widget has no reset button. | Verified on the test phone. |
| FR-055 | F | Other widget content (chosen tracker, category, achievements). | The design allows adding a content provider without changing existing ones. |

### 3.6 Release
| ID | Src | Requirement | Acceptance criteria |
|---|---|---|---|
| FR-060 | C | The owner builds the release with a batch file on Windows 10. | `build-release.bat` produces a signed APK in `release\` from a clean checkout with his signing configuration, and exits non-zero with a clear message on failure. |

## 4. Duration rules
1. Store the start as a UTC instant (and the zone ID at entry, for information).
2. Convert start and now to the device's current zone.
3. `months` = the largest n with `start.plusMonths(n) <= now`. `years = months / 12`, remainder is months.
4. From `start.plusMonths(months)`, `days` = the largest d with `plusDays(d) <= now`.
5. Remaining real time gives hours and minutes (floor).
6. Omit zero units; use correct plurals. Under 1 minute: "Just started". If now precedes start (clock moved), show "Just started" and never a negative value.

| Start | Now | Zone | Expected |
|---|---|---|---|
| 2026-01-31 12:00 | 2026-02-28 12:00 | UTC | 1 month |
| 2026-01-31 12:00 | 2026-03-01 12:00 | UTC | 1 month, 1 day |
| 2024-02-29 12:00 | 2025-02-28 12:00 | UTC | 1 year |
| 2026-03-31 09:00 | 2026-04-30 09:00 | UTC | 1 month |
| 2026-03-07 12:00 | 2026-03-08 12:00 | America/New_York | 1 day |
| 2025-01-01 00:00 | 2026-03-04 05:06 | UTC | 1 year, 2 months, 3 days, 5 hours, 6 minutes |

## 5. Reminder rules

### 5.1 Resolution
Master off means silence. Otherwise the most specific explicit setting wins: tracker, then category, then global default. So one tracker may be Custom inside a category that is Off. Stopped, hidden and paused trackers produce nothing. Global kind switches (FR-024) always apply.

### 5.2 Delivery
- Timing is approximate. Target: within 15 minutes on an idle test phone; battery restrictions may delay more.
- Priority: achievement, then milestone, then recurring. One overflow summary per day is allowed within the maximum (the last slot is reserved for it).
- All kinds count toward the maximum; test notifications do not. Surplus achievements and milestones go into that summary, or the next day's if it was already sent; surplus recurring messages are dropped.
- An event identity (tracker, streak, kind, scheduled time) prevents duplicates.
- Late events are recomputed from current data; a reset cancels the old streak's events.

### 5.3 Message content
- Templates use `{tracker}` and `{duration}`, with at least 8 recurring variants and no immediate repeat.
- Praise what has been achieved. No guilt, shame, threats, comparisons, loss warnings or mention of past resets.
- Automated test rejects e.g. "fail", "lose", "broke", "relapse", "shame", "guilt", "don't".
- Lock screen: show a generic public version unless the user enables tracker names.

## 6. Non-functional requirements
| ID | Requirement | Verification |
|---|---|---|
| NFR-001 | Fully functional offline. | Airplane-mode run. |
| NFR-002 | Cold start under 1.5 s on the test phone (release build). | Median of 5 runs of `am start -W`. |
| NFR-003 | No foreground service or continuous polling; UI ticks only while visible. | Code review, `dumpsys`. |
| NFR-004 | Modular: domain module has no Android dependencies; feature modules do not depend on each other. | Build graph check. |
| NFR-005 | Domain module line coverage at least 90%. | Coverage report. |
| NFR-006 | TalkBack labels, 48 dp targets, usable at 200% font, light and dark themes. | Device checklist. |
| NFR-007 | All UI text in resources with plurals; v1 English. | Lint. |
| NFR-008 | minSdk 26; compileSdk/targetSdk latest installed stable, at least 36. | Build config. |
| NFR-009 | Database upgrades never destroy data. | Migration tests; no destructive fallback. |
| NFR-010 | Contributor documentation explains how to add a tracker seed, achievement, message, reminder type and widget content. | CONTRIBUTING.md review. |

## 7. Security and privacy
| ID | Src | Requirement | Acceptance criteria |
|---|---|---|---|
| SEC-001 | C | No tracking: no usage-access, accessibility, location or contacts permissions; no analytics, ads or crash-reporting SDKs. | Dependency and merged-manifest review. |
| SEC-002 | A | No `INTERNET` permission. | Absent from the **merged** release manifest (checked automatically). |
| SEC-003 | A | Data stays in app-private storage; cloud backup and device transfer disabled. | Manifest and data-extraction rules. |
| SEC-004 | A | Only required components are exported; PendingIntents are immutable. | Lint and review. |
| SEC-005 | A | No signing keys or passwords in the repository. | `.gitignore` and history check. |
| SEC-006 | A | Release logs contain no tracker names or times. | Logcat inspection. |

## 8. Error handling
Database or preference failures show a retryable message and never wipe data. Scheduling or posting failures are recorded in a local, content-free diagnostic and retried on next app start. Invalid bundled achievement data fails the build's tests.

## 9. Workflows
1. **Begin:** open app, pick a tracker, Start (now or past), grant notification permission.
2. **Slip:** Reset, choose time, confirm; Undo if mistaken. Wording stays supportive.
3. **Tune reminders:** Settings, Reminders, global or category or tracker, preview.
4. **Widget:** add from the launcher; it shows the current eligible streak.

## 10. Assumptions and open questions
1. "Digital video entertainment" for the widget follows FR-051. **Owner should confirm.**
2. Each "No …" game genre is its own independent timer.
3. Built-ins are hidden rather than deleted.
4. Single user; English; phone portrait and landscape; tablets not optimised.
5. The batch file may already exist in the owner's folder. If so, adapt it; otherwise create it.
6. Data is lost on uninstall or phone change (consequence of SEC-003 and no export).

## 11. Optional future enhancements
[F] Encrypted or plain local export/import (strongly worth doing next), custom message writing, more widget types, translations, app lock, prompting to reset "No Video Games At All" when a genre tracker is reset.
