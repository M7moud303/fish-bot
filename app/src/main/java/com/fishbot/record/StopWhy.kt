package com.fishbot.record

/**
 * Why a run stopped, in one line, in his language.
 *
 * Every abort used to be a sentence written at the call site, and several of them carried things he
 * cannot act on: a step's internal id, a file name, an image path. So the one screen that is supposed
 * to tell him what happened told him `الخطوة step-0 مش ظهرت` and left him with nothing to do.
 *
 * A [StopWhy] carries the two halves of a useful line: what went wrong, and what he does next. Both
 * are fixed text, so nothing internal can leak into it, and the split between an app-caused stop and
 * an event-caused one is a property of the value rather than a flag each call site has to remember.
 *
 * A value here is a sentence the app can actually say, so it needs a caller. Four of them had none -
 * STEP_UNSURE, SWEPT_CLEAN, TOO_MANY_TAPS and POPUP_IN_THE_WAY - and each one read as coverage for a
 * case that no longer ends that way: the marginal look holds the press instead of stopping, a sweep
 * that runs out ends through the run's own finish, the press cap paces (PACED_OUT), and a popup is
 * dismissed rather than named. They were deleted rather than left as sentences he can never see.
 */
enum class StopWhy(
    /** What went wrong, said plainly. */
    val cause: String,
    /** What he does about it. */
    val next: String,
    /** False when the app caused the stop: the event is not benched for it. */
    val blamesTheEvent: Boolean
) {
    STEP_TIMEOUT("الخطوة مش ظهرت في وقتها", "افتح الحدث وشوف الخطوة دي على الشاشة", true),
    /**
     * The event's own entry picture is nowhere on a screen that holds his other events.
     *
     * The game rotates events out and brings them back, so an event that is simply not offered today
     * looks exactly like an event whose picture aged - and it used to be blamed: one run against an
     * out-of-season event streaked a good row and put it under review, and six benched it, with no way
     * back but his hand, because a benched row cannot earn the success that clears the streak.
     *
     * Nothing to do about it, and it clears itself: the row is untouched, the step pointer is written,
     * and the next run that finds the event again plays it.
     */
    OUT_OF_SEASON(
        "الحدث مش على الشاشة النهارده",
        "مش محتاج تعمل حاجة — هيرجع لوحده لما يظهر",
        false
    ),
    /**
     * The picture the event is recognised by did not match, on the step that carries it.
     *
     * The same repair as any other step's, except that this one is the app's own boundary: it will not
     * re-cut the entry picture by itself, and it says so. It still blames the event - if the entry
     * picture no longer matches, the event's art did change - but the sentence names the picture he can
     * fix rather than the step that "did not appear in time".
     */
    ENTRY_PICTURE(
        "صورة البداية مش بتتطابق",
        "هي اللي الحدث بيتعرف بيها — غيّرها بإيدك من صفحة الحدث، البوت مش بيغيّرها لوحده",
        true
    ),
    /**
     * The step that stopped the run has no picture at all.
     *
     * A recovered or half-taught step, walked past for ever because nothing could ever match it. The
     * generic timeout sentence sends him to look at a step on the screen, which is right; this one has
     * to send him to teach it again, because there is nothing to look for - the picture was never
     * taken. It blames the event on purpose: the row cannot finish until he re-teaches the step.
     */
    /**
     * A step saved without a picture.
     *
     * The run stops: a step that cannot be matched cannot be timed either, so every step after it would be
     * pressed at the wrong moment in a sequence the run can no longer verify. What it must not do is bench
     * the row - he fixes this in ten seconds on the step's own page, and a benched row cannot earn the
     * success that clears it.
     */
    STEP_NO_PICTURE("الخطوة دي ملهاش صورة", "علّم الخطوة دي تاني — مفيش صورة تتعرف بيها", false),
    STEP_NOT_MATCHED("الخطوة مش اتطابقت", "افتح الحدث وبدّل الخطوة دي", true),
    /**
     * The step's picture could not be opened: the file is gone, or unreadable.
     *
     * That is the phone, not the event. It used to blame the event, so a lost file benched a row whose path was fine
     * - and three of those took a working row out of the queue. The pointer to the step is still written by abort(),
     * so he still reads which step needs re-teaching.
     */
    STEP_IMAGE_GONE("صورة الخطوة مش موجودة", "افتح الحدث وبدّل الخطوة دي", false),
    STEP_REPEATED("الخطوة اتكررت أكتر من اللازم", "افتح الحدث وشوف الخطوة دي", true),
    // The wait is named because it is the number that decided this: PressLadder gives the screen 700ms
    // and then four seconds before the second judgment, and on a phone whose capture is slow that is the
    // difference between the row being wrong and the phone being slow.
    SCREEN_STILL(
        // The sentence follows the ladder exactly: 700ms after the press, four seconds after the first
        // judgment, and the second judgment is the one that stops. It named a wait that did not happen
        // when the ladder was two seconds and three taps, and a stop line that reads as an answer it is
        // not is the same defect as a log that counts zero of zero.
        "الشاشة مش بتتغير بعد الدوس — استنيت 4 ثواني بعد أول دوسة، والتانية كمان مغيرتش حاجة",
        "افتح الحدث وشوف الخطوة دي",
        true
    ),
    /**
     * The row was found, its picture matched and the press went out - and the row was still on the screen
     * afterwards. That is not the row's fault: it is a list that took longer to redraw than the check waited,
     * or a phone too slow to have redrawn at all. It used to charge the row, so the first occurrence put a
     * healthy row in «محل نظر» and the reason's own next step told him to do the app's job.
     *
     * False now. The stop still stops the run - the settle and the SLOW_DEVICE conversion are untouched -
     * it just no longer benches the row. If a row that never accepts the press then gets retried on every
     * run, the shape to reach for is OUT_OF_SEASON's: skipped, not charged.
     */
    WRONG_SELECTION("الحدث مش اتحدد", "اختار الحدث بإيدك وشغّله", false),
    // The hint names the row and the button by the words they carry on the screen, and it is one page now:
    // the home row is «اللي البوت شايفه على الشاشة», and the identity teach button sits on that page itself
    // (BrowsePage's tree level) - the accounts level it used to name has had no door since c4c0986f. If
    // either is renamed later, a search for it lands on this line too.
    ACCOUNT_UNCONFIRMED(
        "الحساب مش متأكد",
        "افتح «اللي البوت شايفه على الشاشة» ← «علّم الحساب من الشاشة»",
        false
    ),
    // The sentence became reachable tonight: FlowRunner.serviceGone() ends a run whose service went
    // away, and it used to name the setting by the older name and point at the system settings page,
    // while the row he has to open is labelled «خدمة Accessibility» on home.
    SERVICE_OFF("الخدمة مش شغالة", "شغّل خدمة Accessibility من إعداداتها", false),
    RUN_TOO_LONG("التشغيل قعد أطول من اللازم", "جرّب الحدث لوحده", false),
    /**
     * The run held for cooling events as long as it is allowed to, and stopped.
     *
     * A hold is up to half an hour per event and an event that gets played cools again, so without a cap a queue
     * whose events keep cooling could hold for tens of hours with nothing on screen saying why the bot was still
     * sitting there. Sixty minutes across the run is the cap: with the ten-minute played ceiling the longest run is
     * about seventy minutes, and it still covers one full renewal plus another. Not the event's fault, and not
     * "nothing on screen" - it stopped because it waited, which is what the sentence says.
     */
    HELD_TOO_LONG(
        "استنيت الأحداث اللي لسه متلعبة لحد الآخر",
        "شغّله تاني بعد شوية، أو العب حدث تاني بإيدك",
        false
    ),
    /**
     * Nothing to play, and nothing has moved for a minute and a half.
     *
     * The run used to keep rescanning an empty screen until the ten-minute ceiling, five matches a second
     * with the phone awake, and then stop with the hard-ceiling sentence - advice for a mistake he did not
     * make. This is the honest end: the screen held nothing of his, and it said so.
     */
    /**
     * The run looked again and again at the screen it started on and no step ever matched.
     *
     * It used to say «مفيش حاجة على الشاشة», which is a claim about his panel that the app cannot make:
     * it never left the screen it started on, so it cannot know whether the thing it wanted is one tab
     * away. What it knows is how many looks it made there, and the log says the count.
     */
    NOTHING_ON_SCREEN(
        "لفّيت الشاشة اللي بدأت عليها ومفيش خطوة اتطابقت",
        "افتح قايمة الأحداث لو المفروض يكون فيه حاجة — البوت مش بيسيب الشاشة اللي بدأ عليها",
        false
    ),
    /**
     * The run's time for the work it had is spent, and it stopped between two events.
     *
     * Not the hard ceiling: this is the app's own budget running out with the queue still holding events,
     * and it stops at a boundary rather than in the middle of a step, so no stage is left half-played.
     */
    RUN_BUDGET_DONE("وقت التشغيل خلص", "شغّله تاني لو لسه فاضل حاجة", false),
    TICKETS("زرار ممنوع", "الزرار ده البوت مش بيدوسه — دوس بإيدك لو محتاجه", false),
    /**
     * The press was refused because the automatic run is switched off.
     *
     * Its own reason, because the catch-all said «زرار ممنوع» for it: turning the autopilot off mid-run
     * and reaching a step that presses ended the run telling him the button was forbidden and to press
     * it himself, while the log beside it said "gesture refused: autopilot is off". The app's own
     * sentence and its log contradicted each other about the same press.
     */
    AUTOPILOT_OFF(
        "الأوتوبايليت مقفول",
        "شغّله من الرئيسية — مفتاح «أوتوبايليت»، وبعدها البوت هيدوس لوحده",
        false
    ),
    /**
     * The app waited for its own rate limit and the step's deadline ran out first.
     *
     * Not the game misbehaving: the app holds itself to thirty presses a minute, and a step that needs
     * more than the room left in the window waits for it. Saying «اللعبة محتاجة تهدى» here would blame
     * the game for the app's own limiter.
     */
    PACED_OUT("البوت بيهدي نفسه — الحد ٣٠ دوسة في الدقيقة", "جرّب تاني بعد شوية أو قسّم الخطوات", false),
    /**
     * A picture he marked as a purchase confirm was under the press.
     *
     * The guard already refused, and refusing is right; what was wrong is the sentence. Every refusal
     * said the ticket button had appeared and told him to wait for tickets to run out, which for a
     * confirm that spends gems is advice that never comes true. Not the event's fault, so the row is
     * not benched.
     */
    PURCHASE("زرار شراء ظهر", "اقفله بإيدك وجرّب تاني", false),
    /**
     * A press the app refused, with no word it can put on the line.
     *
     * The next line used to send him to the settings to check that the accessibility service was
     * running, and that cannot be the answer: the frames a run reads arrive through that service, so a
     * run whose service is off has nothing to press on, and the words that do reach this line are
     * TapRule's own - monitor, no run - neither of which the service can cause. He went to a page that
     * was already correct and came back to the same stop. The two refusals the app can name say so in
     * their own values below.
     */
    TAP_REFUSED("الدوسة اترفضت", "شغّله تاني، التطبيق هو اللي منعها مش اللعبة", false),
    /**
     * Android would not take the gesture.
     *
     * The gate cleared the press and the service handed it to the system, which answered no - the
     * service is no longer connected, or another gesture is still in flight. The app knows exactly
     * which of those it was, and it is neither the event's fault nor his: the generic line («التطبيق
     * هو اللي منعها») sends him to look at the app while the phone is the one that said no, and the
     * ticket line would send him to wait for tickets that have nothing to do with it.
     */
    DISPATCH_REFUSED("الموبايل ماخدش الدوسة", "استنى لحظة وشغّله تاني", false),
    /**
     * The bubble was over the point the press was aimed at.
     *
     * Its own reason because the app knows what was in the way, and it is his own control: one drag
     * moves it and the press is judged again. The words are the ones the live line already says
     * ([com.fishbot.safety.TapRule.userLine]), so the card and the notice cannot describe one press two
     * ways - and the generic line no longer sends him to a settings page for a bubble.
     */
    BUBBLE_OVER("الفقاعة في نص الدوسة", "اسحبها من مكانها وشغّله تاني", false),
    /** The panel was over the point the press was aimed at: his own window, closed in one tap. */
    PANEL_OVER("لوحة التحكم في نص الدوسة", "اقفلها وشغّله تاني", false),
    /**
     * The press gate was closed while the run still thought it was live.
     *
     * This is not the accessibility service being off: the frames this run is reading arrive through that
     * service, so a live run with a closed gate is a gate something else closed - a stop path that fired, a
     * touch of his, another part of the app ending the run. Saying «روح اتأكد إن الخدمة شغالة» sent him to a
     * settings page that was already correct, and he came back to the same stop.
     */
    GATE_CLOSED("الضغط اتقفل والتشغيل لسه شغال", "شغّله تاني — البوت كان وقف لوحده", false),
    // It used to say «المحاولات خلصت», which is a cause the loop never observed: what it saw was the
    // entry picture missing from the screen. On a purchase sheet, a reward page or a level-up that
    // sent him off to wait for attempts that were never coming. So the line says the one thing it
    // knows and leaves the cause to him, which is all an app that cannot read the screen can do.
    ATTEMPTS_GONE("مفيش صورة الدخول", "يا الفرص خلصت يا اللعبة عايزة حاجة تانية — بص على الشاشة", false),
    /**
     * The game is not back on the mode's own screen, and the settle has run out of time.
     *
     * The loop reads "the entry picture is gone" as one of two things, and only this one is true here:
     * the game went somewhere after the run - a reward, a level-up, a results page - and the picture the
     * loop looks for is not on it. The other reading, "he is out of attempts", is a claim about his game
     * that the screen has not made. It says nothing about the event, so it blames nothing.
     */
    /**
     * The farm waited, and the game never came back to the screen it starts from.
     *
     * This used to be the same ending as [ATTEMPTS_GONE] - «المحاولات خلصت» - and it fired at the end of every
     * farm, including the ones that worked. That told him the app knew why the game stopped when all it knew was
     * that it could not see the screen it wanted. The two proofs are kept apart now: the used-up picture is the
     * game saying no, and this is the app saying it does not know where the game went. It names no reason, and it
     * does not bench the row.
     */
    END_UNKNOWN("اللعبة مش رجعت لشاشة الحدث", "افتحها بإيدك وشوف واقفة فين، وشغّله تاني", false),
    /**
     * The step did not appear in the time it was given, and it had already been measured as slow.
     *
     * A timeout is the app's answer to "the picture is not there". When the step's own hits say the
     * control takes a while to appear, a timeout is the app's answer to "the app did not wait long
     * enough" - which is not the event's fault, and must not bench a row that was working. This is the
     * second answer, and it is deliberately the only one of the two that does not blame the event.
     */
    STEP_SLOW("الخطوة بتظهر متأخرة", "سيب اللعبة تهدى — البوت وسّع وقتها", false),
    /**
     * The game is not in front: another app, or one of the app's own pages.
     *
     * The matcher never asked whose screen it was looking at, and the scale chain exists to find a picture at
     * another size - so a thumbnail of its own step on the gallery page was a match, and a press there edits or
     * deletes a step. The row is not blamed: nothing about it was wrong.
     */
    NOT_THE_GAME("اللعبة مش قدام", "افتح اللعبة لو عايز البوت يكمّل", false),
    /**
     * The screen holds none of the app's own pictures: it is not the game, or not the game's screen at all.
     *
     * An ad, a maintenance notice, a level-up, a shop page - the run asked "is my step here", got no, and used
     * to blame the step. Three of those bench a row whose path was fine, and the frame that would have explained
     * it was thrown away because the recut never accepts a crop from a screen that is not the game's own.
     */
    UNKNOWN_SCREEN("اللعبة على شاشة مش معروفة", "افتح اللعبة وشوف الشاشة دي", false),
    /**
     * The step ran past a wait the app itself had grown for it.
     *
     * Three different faults used to share one sentence. A step that never appeared is the picture's
     * problem; a step whose taught wait was short is the app's guess being short; and this one is the step
     * being slower than its own measurement, which is the learned wait going stale. Each says what to do
     * about it, and only one of them is about the picture - so none of them may read like the others.
     */
    STEP_OUTGREW_WAIT(
        "الخطوة عدّت الوقت اللي اتعلمته ليها",
        "سيب اللعبة تهدى وجرّب تاني — أو علّم الخطوة من جديد لو بتظهر متأخرة دايمًا",
        false
    ),
    /**
     * The mode can be lost, and the app will not spend it.
     *
     * A wrong run in a mode like this costs him an attempt the game does not give back, and no screen the
     * app can read says whether the run was good. It stops before the first press and leaves the mode to
     * him, with the mode named: the alternative - offering it and quietly not playing it - reads as the
     * mode not being there at all.
     */
    LOSS_RISK("الوضع ده ممكن يخسّرك لو البوت غلط", "العبه بإيدك — البوت مش بيلعب الأوضاع دي لوحده", false),
    // The hint used to send him to «صفحة الوضع» to raise a ceiling that has no control anywhere in the app.
    // It is his own safety limit, not the game's number, and starting the loop again is the thing he can
    // actually do - so that is what the line says.
    SAFETY_CEILING(
        "وصلت سقف الأمان",
        // Not «شغّله تاني»: the ceiling is the calendar day's (FarmBook.key carries the date), so a second
        // start today meets the same check and says the same line. Tomorrow it comes back on its own.
        "السقف بتاع النهارده — بيرجع من الأول بكرة",
        false
    ),
    FARM_BUDGET("وقت اللفة خلص", "شغّل تاني لو لسه فيه محاولات", false),
    // Kept, but it cannot fire on this game: purchaseOnScreen() is treeIsTheGames() && the popup gate,
    // and that gate looks for a tree with text - this game's tree carries none. Nobody reading the
    // farm later should count a purchase stop the app is unable to make.
    PURCHASE_OFFER("اللعبة بتعرض شراء", "اشتري بإيدك لو عايز، البوت مش هيدفع", false),
    /**
     * A dialog asking him to spend something he already has - five elements, a bait, a gem.
     *
     * Its own reason rather than the purchase one: he is not being asked to buy, he is being asked to pay
     * with what is already his, and the two send him to different places. It does not blame the event: the
     * game asked, and the app refused, which is the app working.
     */
    SPEND_ASKED("اللعبة بتطلب تستخدم حاجة", "دوس بإيدك لو موافق — البوت مش بيصرف حاجاته", false),
    /**
     * The game is asking him something: prove it is him, or agree to something that costs money.
     *
     * The run stops instead of answering. A bot that taps through an account challenge and carries
     * on farming is the one behaviour that reads as contempt, and the words are the only thing that
     * tells the two apart - «وصلت 50 جوهرة» and «لاحظنا نشاط غير طبيعي» are the same small «تم».
     * Not the event's fault, so the row is not benched for it.
     */
    NOTICE("اللعبة طلبت حاجة", "مش هدوس، شوف الشاشة", false),
    /**
     * A dialog whose only button is a confirm, on a screen whose question the app cannot read.
     *
     * This game draws its screens, so a sheet's question can be pixels: the tree then holds the button
     * and nothing else. The gate refuses to press it - the same sheet with readable words is the purchase
     * stop, and «تم» alone is what both look like - and the run stops here rather than carrying on to look
     * for a step on a screen a dialog is covering, where the step would time out and the row would be
     * blamed for a screen the app never read. It blames nobody: the app declined to guess.
     */
    UNREAD_DIALOG("فيه دايلوج مقدرتش أقراه", "بص على الشاشة — زرار واحد ومفيش كلام يتقري", false),
    /**
     * The step's picture is on the screen more than once, and nothing tells the two apart.
     *
     * A screen that looks like the step but is not it, and a screen holding two copies of it, are
     * different faults, and he reads the words rather than the enum: this one says there are two of
     * them, so he knows what to do about it. Nothing was pressed - a coin flip between two identical
     * controls is a tap on the wrong thing, which costs more than a stop. Not the event's fault: the
     * app could not tell them apart.
     */
    AMBIGUOUS("الصورة دي موجودة مرتين على الشاشة", "افتح الحدث وعلّم الخطوة على حاجة مش مكررة", false),
    /**
     * The same two placements, and no taught press point to decide by.
     *
     * A different repair, so a different sentence: the picture is fine and the step is missing the
     * point he presses, which one press on the control puts back. Telling him to re-cut the picture
     * sends him to fix the one thing that is not wrong.
     */
    AMBIGUOUS_NO_ANCHOR(
        "الصورة ليها نسخة تانية على الشاشة ومفيش نقطة دُست عليها في الخطوة",
        "علّم الخطوة تاني وإنت بتدوس على الكنترول",
        false
    ),
    WORLD_GONE("اللعبة مش قدامي", "افتح اللعبة وشغّل تاني", false),
    /**
     * The capture stopped seeing a screen that is on.
     *
     * Not the game having gone: the game is in front and the phone is awake, and the frames came back
     * black or empty. Suspending on it told him to wait for a game that was already there, and three
     * minutes later said it was not in front at all. The only thing that helps is restarting the
     * capture, so the line says that.
     */
    BLIND_CAPTURE("الشاشة سودا واللعبة قدامي", "اقفل وأفتح التسجيل", false),
    /**
     * The screen changed somewhere other than the press, and something was on top of the game.
     *
     * Not the event's fault: a sheet, a notice or a reward panel came up over the screen the press was
     * aimed at, so the press could not land where it was meant to.
     */
    POPUP_ABOVE("حاجة ظهرت فوق اللعبة", "اقفلها بإيدك وشغّل تاني", false),

    /**
     * The press landed somewhere other than the control, and the app could not see whether something was over the
     * game - which on this game is the usual answer, because the tree carries no words.
     *
     * Its own reason rather than POPUP_ABOVE: the only thing known is that the press missed, which is equally a
     * layout that shifted, a list still settling or an animation, and sending him to close a window that may not
     * exist is worse than telling him to look.
     */
    PRESS_ELSEWHERE_UNSEEN("الضغطة نزلت برة الخطوة، ومش قادر أشوف لو فيه حاجة فوق اللعبة", "بص على الشاشة", false),
    /**
     * The screen changed somewhere other than the press, and nothing was on top of the game.
     *
     * That is the step's picture matching a control that was not the one he taught: the press landed on
     * something, and it was the wrong thing. The ledger line carries the box and the share that moved,
     * which is what a re-cut needs - this is the one stop where the picture itself is the suspect.
     */
    PRESS_ELSEWHERE("الضغطة نزلت في حتة تانية", "افتح الحدث وشوف الخطوة دي", true),
    /**
     * The press went, and the screen never answered it - not a change, not a popup, nothing.
     *
     * Not the event's fault and not the step's: the app pressed once, waited the full extra rung, and the
     * screen stayed exactly as it was. Blaming either one would put a good row under review for a phone
     * that was busy, which is why this stop is its own reason rather than a timeout.
     */
    SCREEN_NEVER_ANSWERED("الشاشة مردّتش على الدوسة", "جرّب تاني — الشاشة كانت مش بتستجيب", false),
    /**
     * The app is not keeping up with the screen: the frames arrived too slowly, or the step got too few
     * looks before its clock ran out.
     *
     * A hot phone takes a frame, spends a third of a second searching it, and presses on a screen that has
     * already moved. The step then times out - and STEP_TIMEOUT blames the event, so three of those bench a
     * row that was working and tell him to re-teach a step that is fine. This reason says what is actually
     * wrong, and it does not bench anything.
     */
    /**
     * The step's picture was on the screen, and its colour was not close enough to press.
     *
     * A refusal is not a miss and it is not an unknown screen: a placement was found, which means the app's own
     * picture is on that screen. Saying «شاشة مش معروفة» about it sends him looking at the wrong thing entirely -
     * the screen was the right one, and the picture is the thing that changed. The event is not benched for it,
     * because the colour floor is still a number nobody has measured a day of evidence for yet: the line this
     * ending writes carries the score and the colour, and those are what decide which of the two it was.
     */
    COLOUR_REFUSED("صورة الخطوة كانت على الشاشة بس لونها مش قريب", "افتح الحدث وعلّم الخطوة دي تاني — الصورة شكلها اتغير", false),
    SLOW_DEVICE("التطبيق مش لاحق الشاشة", "اقفل تطبيقات تانية أو سيب الموبايل يبرد وجرّب تاني", false),
    RUN_CUT_OFF("التشغيل اتقطع", "شغّله تاني لو عايز تكمّل", false),
    NEEDS_GUILD("المود ده محتاج جيلد", "افتحه من الجيلد لو عايز — البوت مش بيدخل مود جيلد لوحده", false),
    NEEDS_PARTY("المود ده محتاج فريق", "ادخل مع فريقك لو عايز — البوت مش بيدخل مود فريق لوحده", false),
    OUT_OF_WINDOW("المود مقفول دلوقتي", "استنى معاده، أو افتحه بإيدك", false),
    MANUAL_ONLY(
        "المود ده بتشغّله بإيدك",
        "افتحه من قائمته وشغّله — البوت مش بيدخله لوحده",
        false
    ),
    /**
     * The outline was found where the fills were not, and nothing was pressed.
     *
     * The sentence used to offer «أحدّثها من الشاشة لو الشكل اللي لقيتُه هو الصح» - a one-tap accept of
     * the shape that was found. Nothing could do that: the runner refuses to press on a shape precisely
     * because a shape may be shared between two controls, so accepting it would teach him to accept a
     * picture the bot then declines to press. The frame it was found on was in hand at that moment and
     * is gone by the time he reads this, so his route is the one he already knows: teach the step again,
     * from the screen it is on now.
     */
    PICTURE_CHANGED(
        "الصورة دي شكلها اتغيرت",
        "علّم الخطوة دي تاني من الشاشة اللي عليها دلوقتي — مش هدوس على الشكل لوحده",
        false
    );

    /** The whole line: what happened, then what to do about it. */
    fun line(): String = "$cause — $next"

    companion object {
        /** The step number as he sees it, never the internal id and never a file name. */
        fun stepNumber(index: Int): Int = index + 1

        /**
         * What the game says when it has nothing left to give him today.
         *
         * Not a count and not a number: the wiki numbers did not match his game, so the app reads the
         * game's own words instead. Arabic is matched inside the phrase, because the same words arrive
         * with prefixes and suffixes attached; Latin is matched on word boundaries, so «out of» does
         * not fire on the middle of a longer word.
         */
        val NOTHING_LEFT = listOf(
            "لا يوجد", "استنفدت", "انتهت المحاولات", "مش متاح"
        )

        /** The Latin half of the same list. */
        private val NOTHING_LEFT_LATIN =
            Regex("(?<![a-z])(no attempts|not enough|out of)(?![a-z])")

        /** True when these words are the game saying there is nothing left to play. */
        fun saysNothingLeft(text: String): Boolean {
            val t = text.trim().lowercase().replace(Regex("\\s+"), " ")
            if (t.isEmpty()) return false
            if (NOTHING_LEFT.any { t.contains(it) }) return true
            return NOTHING_LEFT_LATIN.containsMatchIn(t)
        }
    }
}
