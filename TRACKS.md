# TRACKS

One row per workstream. Nothing is worked on that is not in this file. State is one of **open**, **green** (pushed
and its CI run completed success - it builds, which is not the same as working) and **merged** (in `main` and
shipped). Every sha here is a commit on `main`; `wip-merge-276b` is kept as history and no longer pushed to.

CI compiles and does not run tests. A green row means «بيتبني». Where a change is not proved by a test that ran
here, the row says which test would prove it.

| Track | What it does | State | Latest sha |
| --- | --- | --- | --- |
| Out-of-season stop | The entry-absence rule reaches all three of the entry step's endings (SKIP, RETRY, STOP), so a row whose picture is absent on a screen holding his other events stops without a streak, a bench or a re-teach demand | green | 359c997b |
| Hub discovery sweep | One pass per empty run over the hub: counts the rows, keeps a picture of each row it cannot name, presses one tab band and nothing else, writes nothing to a taught row | green | 6f632b78 |
| Step library version | A library written by a newer build is refused whole rather than half-read and written back | green | 97be200f |
| Stop pointer split | The step a reason is about and the step the last run stopped at are two keys: `reviewAtStep`/`reviewOfSteps` are written with the reason, `lastStopStep`/`lastStopOfSteps` on every stop, and `stopStep`/`stopOfSteps` answer from the latest stop with a fallback to the review keys for rows written before the split | open | - |
| Stop reasons | StopWhy holds only sentences the app can say: the four values nothing referenced (STEP_UNSURE, SWEPT_CLEAN, TOO_MANY_TAPS, POPUP_IN_THE_WAY) are gone, and the header says a value needs a caller | open | - |
| Element slots | The element reading is no longer called on the hot path to be thrown away | green | 2bf0cac5 |
| Release build | buildTypes.release runs R8 (minify + shrinkResources) with a rules file written from what the code actually does, signed with the machine key or the phone's debug key; CI builds and uploads it beside the debug apk | open | - |
| Teach fold | A block played twice is no longer folded into a loop: the teach is kept whole and played whole, because the save writes no loopStart/loopEnd and the runner reads neither | green | 2e4eedc5 |
| Entry picture as a step | The review holds the entry picture as the step, not as a number, and refuses to delete it | open | - |
| Diagnosis reading | The empty-tree case stops being a permanent fault when the app is demonstrably reading by picture | open | - |
| Self-tuning bounds | `matchThreshold` leaves SelfTuning's bounds; nothing reads it | open | - |
| Noise floor | The floor is cleared where a run arms, and only samples whose spacing matches the run are kept | open | - |
| Seen count | The event card counts the steps the bot can see, «2 من 5» when that is not the whole story | open | patch rd-ui2-seencount-e5aeb5a6 |
| Stage end elsewhere | A stage that never closed says the screen in front is in the way instead of doubting the app | open | - |
| Red dot | RedDot reads at the width its numbers were measured at and over the row's gutter, so it fires on the dotted row | open | - |
| Hold policy | The per-member hold comes from HoldPolicy.holdMs(status), so a cut-off event can resume at once | open | - |
| Resume mark | A resume starts at 0 when the step's picture is not on the screen, and a failed resume clears the mark | open | - |
| Per-frame fold | A found step learns once per visit, not once per frame | open | - |
| Teach record | A whole teach is remembered and its event page opens with «اتحفظ: N خطوات، شوف الصور» | open | - |
| User-touch bridge | Shape 2: the runner registers a lambda where it starts and unregisters where it ends | open | - |
| Plan line | A run says what it is about to play and what it is skipping, before the first tap | open | - |
| Run day | A run credits the day its attempts were spent on, and the checkpoint survives midnight | open | - |
| Trim and ledger | The ledger's trim reports what it kept and how many lines it dropped | open | - |
| Marker sweep | The marker helper is the only reader of a seam, plus the stacked KDoc at CaptureService.kt:2265-2279 | open | - |
| Board reader | A pick board is read and played to exhaustion; the multiplier row is never pressed | open | - |
| Learning layer | Screen fingerprint (dHash 64-bit), event clustering, step-path optimisation, adaptive outcomes. Parked: does not start until the basic loop works on his phone and the cleanup is done. The parts that already exist (adaptive wait via WaitBudget, event ordering via EventQueue, fragile-step notes) are extended, not duplicated. Auto-moving a taught coordinate is out, on his rule that nothing he taught changes without him seeing it | open | - |
| Guide accuracy | Every control the guide names exists on screen with that label: a guide that names a control that is not there is worse than no guide, because he goes looking for it | open | - |
| Two reds | GuardWireTest and TicketGuardRemoveTest have not been executed since the fixes; a local test run does not fit in one call here | open | - |
| Dead members kept by the rule | Eight private helpers in HomeActivity that nothing calls - `dpF`:4320, `floatingGold`:1015, `layOut`:2231, `metric`:1360, `optionRow`:2422, `sectionLabel`:3831, `selectorRow`:2338, `switchRow`:611, 240 lines of the file's 4,614 - ship in every APK because `proguard-rules.pro:23` keeps `{ *; }` on the class the system instantiates by name. `-keep,allowshrinking` on that one line would let R8 delete them and unblock its optimization of the class; it waits for a build that publishes `-printusage` and one run where the main screen opens | open | - |
