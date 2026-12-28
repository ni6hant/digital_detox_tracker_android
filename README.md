# Digital Detox Tracker (working title)

An open-source, offline, **fully manual** Android app that helps one person run a digital detox. The user starts a timer for each thing they are staying away from, sees how long it has been in human-readable form, and receives positive encouragement on a schedule they control.

## Problem
Screen-time tools usually monitor the user. This app monitors nothing: the user declares when a streak starts and when it resets.

## Objectives
1. Show elapsed time per tracker in years, months, days, hours and minutes.
2. Give highly configurable, always-positive reminders (core feature).
3. Put time since the last digital video entertainment on a home-screen widget.
4. Reward progress with extensible achievements.
5. Stay private, modular and easy for any developer to extend.

## Scope
**In:** manual timers, reset to now or a past time, default and custom categories, reminders, achievements, widget, local storage, Windows release script.
**Out:** usage monitoring, app or site blocking, accounts, cloud sync, analytics, ads, social features, iOS.

## Default trackers

| Category | Trackers |
|---|---|
| Social Media | YouTube (except Shorts), Twitter, Reddit, Twitch, LinkedIn |
| Short Form Video | YouTube Shorts, TikTok, Facebook, Instagram |
| Video Games | No PvP, No Roguelikes, No Roguelites, No Live Service, No Deck Builders, No MMORPG, No Management Games, No Video Games At All |
| Other Digital Entertainment | Movies, TV Shows, Live TV, All Other Forms of TV |

## Architecture at a glance
Native Kotlin, Jetpack Compose UI, Glance widget, Room + DataStore, AlarmManager-based reminders. A pure-Kotlin domain module holds all time, reminder and achievement logic. No network permission.

## Documents
| File | Purpose |
|---|---|
| [SRS.md](SRS.md) | What the app must do, with acceptance criteria and assumptions |
| [ARCHITECTURE.md](ARCHITECTURE.md) | How it is structured and why |
| [IMPLEMENTATION.md](IMPLEMENTATION.md) | Milestones and testing |
| [AGENT_PROMPT.md](AGENT_PROMPT.md) | Operating instructions for the coding agent |
| [.agent/STATE.md](.agent/STATE.md) | Implementation progress |

## Licence
Assumed **Apache-2.0** (change before first publication if you prefer GPL-3.0).

## Distribution note
Google's Android developer verification applies to certified devices in Brazil, Indonesia, Singapore and Thailand since 30 September 2026, with global expansion announced for 2027. Installing through ADB is unaffected. Before sharing APKs publicly, check the current registration rules.
