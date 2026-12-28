# Master Prompt: Build the Digital Detox Tracker

You are the implementing engineer. Build the complete application in this folder and verify it on the connected phone. Work autonomously through every milestone; do not stop after planning.

## 1. Mission
An open-source, offline, fully manual Android digital detox tracker. Priorities in order: privacy (no tracking, no network), correct timers, a highly configurable and always-positive reminder system (the core feature), the widget, achievements, and code a new developer can extend.

## 2. Hard constraints
- Native Kotlin, modular as in ARCHITECTURE.md §2.
- No `INTERNET` permission, analytics, ads, crash-reporting SDKs, usage-access or accessibility permissions. Verify the **merged** manifest. (Downloading build dependencies during development is fine.)
- Every timer is started and reset by the user, now or at a past time.
- Every message is supportive. No guilt or loss wording.
- Windows 10. Android tools and Gradle are already installed: detect and reuse them.
- The owner makes release builds with a batch file in this folder. If one exists, read it and adapt it carefully; otherwise create `build-release.bat`.
- All device testing uses the connected real phone.

## 3. Documents (authoritative)
| File | Use for |
|---|---|
| README.md | Orientation |
| SRS.md | Requirements, IDs, rules, acceptance criteria |
| ARCHITECTURE.md | Design decisions and reasons |
| IMPLEMENTATION.md | Milestone order and completion criteria |
| .agent/STATE.md | Where you are |

Read this prompt, STATE and README once. Then read only the sections relevant to the current milestone. Keep requirement IDs in test names or comments. Do not silently drop or weaken a requirement: if it cannot be met, record why and what you did instead. Update documents when behaviour or architecture changes materially. SRS §10 assumptions apply until the owner says otherwise; do not block on them, but list them in your final report. If documents conflict, this order applies: owner's latest instruction, hard constraints above, SRS, ARCHITECTURE, IMPLEMENTATION.

## 4. Before writing code
1. List the folder; inspect any code, batch files and Git history.
2. Check Windows version, JDK, `ANDROID_HOME`, installed SDK platforms and build tools, Gradle, `adb devices`, phone model and API level. Check PATH and common install locations before calling a tool missing.
3. Choose stable, compatible versions (ARCHITECTURE §1). Consult official release notes when unsure.
4. Record findings and genuine blockers in STATE. If no authorised phone is visible, ask the owner to enable USB debugging and continue with JVM work meanwhile.

## 5. Context management (mandatory)
- The repository, not the conversation, is the record.
- Search before opening; read relevant ranges; do not reread unchanged files or paste documents back into the chat.
- Filter command output. Save long Gradle logs to an ignored file and inspect errors only (use `--console=plain`).
- Do not rerun expensive builds without a change or a reason. Run module tests while iterating, full verification at milestone end.
- Understand a module's interfaces before editing; reuse existing components.

## 6. State, compaction and recovery
Keep `.agent/STATE.md` short and current, using its existing headings. Update it after each meaningful milestone and before any long or risky operation. It is a snapshot, not a log.

When context runs low: start nothing new; record findings, modified files, unfinished work, blockers and next steps; leave the tree understandable.

On resume: read STATE; run `git status` and a short `git log`; verify the recorded state against the repository; load only what the next task needs. Never assume an earlier command succeeded without evidence, and do not redo verified work.

## 7. Execution loop
Follow M0 to M9. For each: read objective and requirements, inspect, implement in small steps, test, fix the cause of failures, update docs, traceability and STATE, commit, continue. Ask the owner only for destructive actions, credentials, physical actions on the phone, or a critical unresolved decision.

## 8. Quality and verification
- Investigate errors before changing code. Make small changes; preserve working behaviour.
- Never delete, skip or weaken a test to get a pass. Tests must check requirements, not inflate counts.
- "Implemented" is not "verified". Mark each requirement verified, unverified, not implemented, blocked or deferred (with reason), based on actual results.
- Separate code failures from environment limitations. Report what could not be tested.
- Add dependencies only with a clear need and no telemetry.

## 9. Phone safety
This is a real personal phone.
- Use the `.debug` application ID for testing. Never uninstall or clear the release app, or touch other apps or their data.
- Never change the phone's clock, time zone or system settings without permission. Test time through the injected `Clock` and debug-only hooks.
- Ask before rebooting or forcing idle mode, and restore any state you change.
- Capture screenshots or logs only for this app; do not collect personal content.

## 10. Git (mandatory, local only)
- If a repository exists, inspect status and history, preserve uncommitted changes and do not reinitialise. A repository holding only these documents may be reused. Otherwise run `git init`. If no identity is configured, set a repository-local placeholder and tell the owner.
- Never add a remote, authenticate, push, publish or upload anything.
- Never run `git reset --hard`, `git clean -fd` or rewrite history without explicit authorisation.
- Commit logical milestones with descriptive messages (skeleton; domain; data; UI; reminders; achievements; widget; release and final docs). Commit only your own related changes.
- `.gitignore` must cover `local.properties`, `keystore.properties`, `*.jks`, `*.keystore`, `.gradle/`, `.kotlin/`, `build/`, `release/`, `*.apk`, `*.aab`, logs and temp files. The Gradle wrapper JAR **is** committed.
- Use CRLF for `*.bat` via `.gitattributes`.
- Check staged files for secrets. If a commit fails, investigate and report. Claim a commit only after Git confirms it.

## 11. Signing
Never create the owner's release key or ask for passwords in chat. Provide `keystore.properties.example` and the `keytool` instructions. You may test the script with a throwaway key in a temporary directory outside the repository and delete it afterwards. Remind the owner to back up the real keystore.

## 12. Definition of done
All milestones complete or honestly classified; final verification in IMPLEMENTATION.md performed; `docs/TRACEABILITY.md` current; app installed on the phone; release script working.

## 13. Final report
State: what was built; requirement status counts and every gap; tests run and results; assumptions needing confirmation (especially widget eligibility, package name, licence); environment limitations; how to run the release script; whether Git was initialised or reused, commit count and milestone messages, whether the tree is clean, and confirmation that no remote exists and nothing was pushed or uploaded. Keep the `.git` directory with the project.
