# Builds

Every debug APK that was handed over, newest last. The versionCode is what an install
compares, the commit is the tip it was built from, and the sha256 is the file that was handed
over - so a build on a phone can be traced to the commit it came from without trusting a name.

This is the list of builds somebody received, not a list of every green run: a run that is not
here is a run nobody was handed. The same commit built twice is two rows with two versionCodes
and two different sha256s, because the version code and the file are both different.

Signed with the project's debug key (`c4b8bf382b9e598f61b9aa6ab8c8b8dfa4931b9e18442fa55da4ce0633d63355`),
so every build installs over the one before it. The release signing key is not in this
repository and never will be - see the README.

| versionCode | commit | sha256 | what changed |
|---|---|---|---|
| 269 | `61d9a40f` | c7c4a6678851ff7156e341e0b11d3a37d62bf47097e0ca86605d2bc5cec0673a | the flow reader builds the row's side too, so a borrowed step keeps his press point |
| 1309 | `ba38bf3b` | a3b324e2b228df0d7701abeec419d2b084713fbf25fe34f2ebd8713d55f2d372 | the version code comes from the build, not from a number someone remembers |
| 1344 | `d1efe11a` | 16fa842a406b55c999ac635967ebb90dbff9c4c812e9339918bdf8cf2b91ded0 | three ledger lines are stamped with the wall clock, not the frame clock |
| 1348 | `9607bb9c` | 7590bcf2aa896c0c893ac175dbf501e0d41168f795f61bb835cbe8fa5ce707cc | the debug keystore is committed, so the build that points at it has a file |
| 1349 | `93a2ee9e` | 622ffe924c697de56e91e2a0e82b10c44be9013d09b136fa23a1af2c34a19bd4 | a name equal to the field's own hint is not a name, and a dead teach is not running |
| 1351 | `5bd7bc18` | a981d3ef3431589336b97a251ae9f1e0aa797d60d93de53fbbe0331ee6785576 | an app the system hides from us is unknown, not a system surface |
| 1353 | `ae41f780` | ba5b31ca12a1226558d1de3293b1386c1d9d4706830aba3f4b536732c98b294c | every press is watched, and the ledger says whether anything was promised |
| 1354 | `275147c7` | 6778a8fd2945b0ea099bd6c263790c0a736c7031ec71390bf26464cd649a3fe6 | a teach writes down what its press is expected to do, and says it is the app's default |
| 1374 | `5c30b94a` | 977ad68207a7b023b09034dc5e805f751b40d40e8e6123a0bb600698bd30b45e | a skipped run gets its own count in the report header |
| 1391 | `8f7d9661` | bda284a537ac10f2f8cbad41be3b07a84cebdeaf6a48e9657abc764992f9313d | a test that the step's record is written and read under the same keys |
| 1407 | `b82c4232` | 6fc9c86a37d44ca290758e8d1dc2098cf742c0499b2c8001677f8dc73133c9d1 | the prune keeps the stage pointer it was deleting |
| 1413 | `fd351d44` | 98fe9210b6bf7ab76bc05aa6c28a851dc77ff6256c435ae97b73fc26545bc61d | the backup goes where he picks it, not into the folder the uninstall deletes |
| 1415 | `ca307c72` | d3bffccb64610781d285bfcd3f067beab2bc1d29c436d88d6bce32af2e8b0d46 | the backup counts the pictures in both folders a row's pictures live in |
| 1423 | `b9264bac` | d752809302118e767428d0110f60ec580011eb8a52e13c72ea8fd8e7eb85617a | a cancelled gesture is cleared once, whatever the press did |
| 1443 | `7b9ea335` | 58e18f8c0446a736647bde5a258968311ea26b7fd96510679f311fdeaf81e281 | the summary says whether a touch arrived at all, not only whether a recording took it |
| 1447 | `091b7185` | 5b91788b481b98d3e91fab368b0bc657a719c0c2816a4dc18f78eb7ea730d73b | the pick is taken at the top of the session, so it cannot outlive it |
| 1448 | `053ec90a` | 41a12333688232f0b6825d42cdd65b293ab6e542c1a213306f740289f51fe34c | teach: the touch count is one session's, and it survives the recorder arming |
| 1454 | `f3f4fb8c` | deeb47961862bd67ed274df3ec0449ddd2405376bd225d94f03eaf832e92384c | a launcher is never learned as the game, and one already learned stops deciding |
| 1459 | `bf11b69e` | 7548f6a76305d7cb7106dc271a9b825240f4e46c80fad1fb13aa11e251416dd5 | the export watermark goes with the file it counted |
| 1464 | `c77a57f3` | 3afe69420d5614ed0b691897c31270cf0115dbeeed848f67e10cc4eef20781ad | the exports are pruned to twenty, and the list says which of them it is showing |
| 1467 | `c691fe95` | 440ccbcc23d394a0e8c60919d1561b266bba15e5b9c2a49ec3e633764850eef6 | log: the export carries the half that rolled over, not only the file it landed in |
| 1484 | `647fd31f` | 29789a233799126e6e461f514b16adce0f2f422241628c629c3c79ecf6ebd30b | the noise floor only learns from pairs that are idle on both sides of a press |
| 1487 | `62f90b58` | 08d3f4dbb5ab48eaa8340574844fe08e1d694e7e94c43b9336d3e735b51e5452 | the log's parked count has a sentinel, the game package can be learned again, and one object owns the tick |
| 1492 | `24a06d9c` | 76509ceb7931f4baa789ae8ea254042063438013c01c58b54890e58a35b0dac9 | the ticks live with the rows, one set per account |
| 1498 | `87c31fa9` | f430c7600304566e88233db30e1b3575ddb886fa16177cf3fd73af677bad1898 | one local for the selection, and the queue's own members are what the summary counts |
| 1499 | `b7c35bd6` | 10547a24fefa428308a253a2e12488c59ab3d0aae2635736bc3e51d80c7ffd08 | the summary follows the reason instead of replacing it, at every door |
| 1502 | `0efa4de2` | 8946fbbb352f048011820141707a01ea9f6c761dfce1c7565e225cf2516d23b4 | the stop line names the waits the ladder actually makes |
| 1505 | `f44394f6` | fffa2bff7bdd6eb927b6f74c527bbcbc40a702bc4e3d80ad8c0cfa835a45c2fb | every run says its line over the game, and the toast carries the short form |
| 1510 | `bb8aa6ce` | dd7137db624d814043955230f5b33dc35c7ca04601b3a3ae6cc6e26dc0dc7995 | a press outside the game stops naming the game |
| 1513 | `ed7371c2` | da662767afdc9bea9c1934d37eab84fc194e79a583381d0ef5e9a970343205c4 | a walk that pressed nothing writes its run and is not counted as finished |
| 1514 | `2c13a9c6` | 0a2fb22f2cc2fb215431af146366aa4825d557e2785bbf6099c52152011ebcc3 | stage: the two looks that decide a stage is over share the frame's Screen |
| 1516 | `f8741191` | 5f6b8a56076476623f0a2737e5304883b8d252df34dff3de02248181a7860dec | a walk with no press has its own verdict, and a failed read says so on the page |
| 1517 | `02fe763d` | 1142b71da944afcaf0b1bb56a4c48ea48cf8f5ec619a81e93ae99a0ad1cf354f | the two stamps the hold compares survive the prune that was deleting them |
| 1520 | `21d69612` | 524ddb740710da985ab078c665b3a39df1a6d197398bcd70959442307d08adc4 | every fault that stops the start chain is on the page, not only in a field nobody read |
| 1525 | `865dfd92` | 0a1e824c8e99206c6ee2397c7e46dab23939505d21bc8133e96fa05ec9b756de | a row still being read is not a missing row, and the bar remembers the row per account |
| 1526 | `aa80f192` | a2cdeb7cd5cc7adc0542a66eae9ec8ffed654ca1126838112ea93dd872590904 | a mode picked while a session runs is not stored for the next one |
| 1530 | `2ec96b1c` | cedd31292b9b009b1b58b2676588ee9f5340ecacd869fb4b8696a1902d5b0c4a | a guard whose seed failed gets one more try per process |
| 1533 | `5ee3f2bb` | f5c49753b0831d0e44ba391708eece5a56a333266a57be92a6206e09d1ed804e | a benched row is named as benched, not as a row with no path |
| 1536 | `6672febe` | 6dc09bbc5b3c8f40cc27bff628488bc97abf40ede3b843fb5761d555e64868dd | a measured zero is not an unmeasured one, in the first-try count |
| 1540 | `be0ff747` | f47c56c75f49173964fde563aee0351b6c646714a3394373df894225ba5d1c77 | a new session does not inherit the last one's verdict, and the comment says what the rule is |
| 1541 | `e0995f93` | f807a4e12635f2b8c309507b851cfd0aa5575edc94cd43f9d4de3f4cbee9b5ab | discover: the sweep reads the frame through the frame's Screen |
| 1543 | `b493bc6a` | 05dc8aef5d3914a9ffe4ab60ed5ec1291112be07beaeeba0a7baee4d62b2d723 | the gesture lines leave safety.log for the mechanism lens |
| 1544 | `b545a972` | a4478949b56710c5c32565f0c78285051ec3a66cdf63ffe833114a9e97f8dac7 | the run's end line names the account its begin named |
| 1547 | `0d9492db` | d318a75a0eb71df0a02a4ef00bd19139e12be20f59a6c5bbe4b39f43a10f6fcf | the last press of an event is settled before the event is judged |
| 1548 | `02d6862d` | 5004fc27fce52e11934bf15364ef26368487fa8763a2dc5286f36b55b8f469af | behind: the last two durations in the frame path come off the monotonic clock |
| 1549 | `183cfd55` | 9da74ed9f886fb16215f88225a150137ec83d0dfdb614d059361d8679c02d9e2 | the event page has no run lambda left to call |
| 1550 | `460ecf90` | 11c016733925681501d5611e38b3ad259bf11349d23390468bae8bae33de74bd | the farm ceiling is one account's day |
| 1553 | `aaeaff4a` | b10067a2cccd62e90fd2c2e92c7e9b878347658f2ef22e3db37b92b91d43adba | the tree's age is a duration off the monotonic clock |
| 1556 | `e9574e64` | 51b43d995278d012f3824ce89802a6d71a97669195a107de60b35d1eaa4631d0 | a row whose steps were rewritten is not the row that ran |
| 1558 | `a23bfe6c` | c8dbaec7f12b2be1a2de9b78a5492abdc5a4028c86b71e33cedfcc9b2dae525c | the frame cost sheet loses the line that measured the same page twice |
| 1560 | `e1c7c458` | 86b482c7685e107b7633236d5006c41486da6b6ca4ff3223fb37fd5a3fcf0926 | a run's presses are counted per run and written on the line that closes it |
| 1564 | `cc55ba80` | 37f8848504d0aa99702a551cfdedfb04d153860a29cf8fcc194819aafff43a8a | the report prints what the day's runs cost in presses |
| 1566 | `7fa1c3a0` | 2dd19709e7d08e4a892f5fd25b6c2ecf2c86bb7c41396f5d97c7bae2b2cead7e | a picture that will not decode is remembered as one, not as a miss |
| 1568 | `377720af` | 5f859126e04e26fc9b769d351deae7037752721809c53901ac46f40a4b0c984e | the zero-press assertion counts two runs, not one |
| 1571 | `a163ac47` | bc9507c74edd7650bf3a6ce39b577d4ef4e79db390f87ada30d3171f8d12317f | a picture that will not read is not an event that is not on the screen |
| 1572 | `0fe1cd73` | bac17f47e779144edd0d779cef042f3c96a8ad4364e1f55540768a21a3b9cf4d | count: an event counts on the day it finished, so the page's two numbers add up |
| 1574 | `32072b8a` | 9965891c3b716eb61e6c420dcac11e0b13ffb1e674a3322e9e5dd458297c40fb | a run open at midnight counts on the day it closed, and a killed run is not covered |
| 1575 | `975d75c0` | 3aeb96651bc2b518b01d33f0456235b31619b5c8cc163c29357e1468a76609b3 | a report taken during a run does not call that run unaccounted |
| 1576 | `0b30d162` | 7d85cd24375229858041d9ee2e6e84c68efb57ab0026945092f5677a3216c4a3 | scoreAt: the product is summed in the same walk as the window |
| 1577 | `5318b68c` | c84973993b424899d0e01eaa2f26fa8031befe18e66e4518c9908dbdde0c2356 | the event page's tick turns over where it is, instead of rebuilding the page |
| 1582 | `07d93c7d` | c80de962f131ed949df93e6a7bdd2efb4fa8dbdf223acc5b420790ad94933f20 | a switch he set is written when he sets it, and reading it writes nothing |
| 1589 | `e2cd9de5` | 68921e569e3ae5150365b7e9f7cf63a5cfbecab8bd9c0ad7476091b4711835a5 | the page bar names the autopilot gate, and a lens he turned down stays down |
| 1590 | `1630b097` | 2af76453db8c1eeef9b95b1b149ad171edbdd2a9a08308910da8473a2b6bf202 | the unaccounted line asks whether a run is open, not whether a session is |
| 1591 | `7007c9dd` | fa729b6fbf9075fc0ed5350767bb2a6fe68b93afcfd99e46f681c6ebfdc4f6cd | the overlay switch keeps his off across a kill too |
| 1592 | `16b4a736` | eb64b7858fdb073a42b40d1d37df463c4c7e7ad177e50dc7ecfacf10c9381c44 | publish the builds and the tracks' patches |
| 1599 | `05874dc7` | b7f918386fde7215fa0950ae178d23320760f8c71a7f0deb7005c2b9caeda851 | the switch that swallowed the touch, the values the cells read at press, the recording tile, the ceiling line |
| 1603 | `db34a241` | 105bae584508d6eb51fc2688130175af51f492f7fc79c76dd7662dd9d96a4d02 | the effect reading judges only a pair close enough to be the press's answer, and an unlooked press says why |

## The pure half of the test suite, without Gradle

`tools/pure-tests.sh` runs the tests that need no Android: it compiles the app's main sources, then every
file in `app/src/test` that mentions no Android class, then constructs each test class and calls its
`@Test` methods by reflection. The JUnit annotations and assertions are stubs written inside the script,
so it needs no JUnit jar - only kotlinc, a JDK, `android-all.jar`, `json.jar` and the generated `R_*.kt`
files, all passed as environment variables:

    KOTLINC=/path/kotlinc JAVA=/path/java JAVAC=/path/javac \
    ANDROID_JAR=/path/android-all.jar JSON_JAR=/path/json.jar \
    R_FILES="/path/R_fishbot.kt /path/R_glasskit.kt" tools/pure-tests.sh

**Snapshot, not the tree's state.** The last full run was on `69a44e8b`, 30 Dec 2026, from the module
directory: 140 classes, 690 methods, 690 pass, 0 fail. Of 341 test files, 140 are pure; the other 201
need Robolectric or an Android class.

The six classes written on the night of 29-30 Dec, on that sha:

| class | methods | result |
| --- | --- | --- |
| `StepKeySetsTest` | 3 | 3 pass |
| `BackupManifestTest` | 4 | 4 pass |
| `LedgerRunsTest` | 3 | 3 pass |
| `StepNumbersTest` | 4 | 4 pass |
| `BuildSeamTest` | 2 | 2 pass |
| `DispatchNotTakenTest` | - | not run: Robolectric, `ApplicationProvider`, `ShadowAccessibilityService` |

Two classes were added after that sha and are not in the number above: `PlayBudgetAccountTest` (2 methods,
`f5496759`) and `GestureOutcomeTest`'s new reading. Until the script runs on the top, they are unmeasured.

The two failures that stood at `cb51373d` both pass here, and what they were is worth keeping: the marker
lines in `LedgerShare.runsLines` printed whenever the legacy `run=begin`/`run=end` count differed from the
seam count, which was every day that had a run (`96016790`), and `ShotWindowTest.kt` and `SoakTest.kt`
named `/tmp/render` directly, so their green depended on which class ran first (`76be1aab`).

Two classes only pass from the module directory, because they read files by a path relative to it:
`NavDirectionTest` (`src/main/res/anim/*.xml`) and `StepKeySetsTest` (`src/test/java`, and its own
`src/test/vacuous-baseline.txt`). Run from the repo root they fail with `FileNotFoundException`, which is
a fact about the runner and not about the app.

What it does not cover: the other 201 test files in `app/src/test`, which need Robolectric, a `Context`, a
`Bitmap`, a `View`, `SystemClock` or a `Uri`; tests that read files relative to the module; Gradle's
flavours and generated sources. A green run here is a lower bound on the suite, not the suite.

## The pure-test runner can lie two ways (tools/pure-tests.sh)

- A test file whose `@Test` functions sit at the top level compiles to a class with no constructor; the runner reported every method in it as "no instance" instead of running them (3 methods, 5962c326).
- A relative path to a jar drops off the classpath in the run step, which happens inside `app/`; eight tests then ran against android.jar's `org.json` stub and failed with `Stub!` (5962c326). Every path is made absolute now, and the json jar's sha256 is checked.

## The day's `pressed` widened (14abe3c4)

- `done=` was never a verdict on an event: it is true for a real run that pressed at least once, so the old `pressed` column was already the count of events that ended without failing. That number is printed as `finished` now.
- `pressed` counts failed events too, because the bot did press. THE MEANING WIDENED: on a day with failures it reads higher than the same number would have read before 14abe3c4.
- A failed event writes its own line now (`event=fail`, with `step=` and `of=`). Until it existed a failed event was in no count at all, and a day of twelve events where eight failed read as a day of four.
- 14abe3c4's own commit message lost the words `pressed` and `finished`: it was written in double quotes and the backticks were run as commands. The code is what it says; the message is not, and this section is the declaration it lost.

## One null carrying two meanings (fea7b483)

The backup manifest check was not missing: parseManifest already refused another app's key. What it did was answer null for two different files - a stranger's zip, and his own backup written by a newer build - and the restore page then said «الملف ده مش نسخة من التطبيق» about a file he made himself. The fix was to split the answer (manifestHeader, no version gate, null only for a stranger), not to add a check. When a reader reports "X is not checked", check first whether the check exists and the *answer* is overloaded: that is the more precise statement, and it is the one that belongs here.
