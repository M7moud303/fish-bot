# Proposals — what the learning module offers, and what a page must show

Internal spec from the self-learning track to the UI track. The module is `com.fishbot.learn`
(`AttemptHistory`, `ThresholdPolicy`, `Recut`). It decides nothing; it produces at most two kinds of
proposal from the run ledger, and a person accepts or refuses each one. Nothing here asks the UI
track to design the module, only to show what the module already says.

## What a proposal is

Two kinds, one shape.

| kind | from | to | the sentence (Arabic, from the module) |
|---|---|---|---|
| raise threshold | 86% (today) | 88% (proposed) | أعلى miss 85%، أقل hit 93% — ارفع الحد |
| new picture | the taught picture | a crop of his own screen | الصورة القديمة جابت 58% — دي صورة المنطقة اللي كانت فيها |

A proposal carries: event id, step id, the two numbers or the two pictures, the sentence, and the
reason it exists. It never carries an action.

## What it is never

- Never shown mid-run, never applied by itself, and a run never reads a value nobody accepted.
- Never a lower threshold for an old picture. If a step is failing and no number separates its hits
  from its misses, the module proposes a new picture instead, or nothing.
- Never two proposals for the same step at once. The newest evidence wins; the older one is dropped.

## States a step can be in, and what the page says for each

1. **Nothing to propose** — not enough history yet (fewer than 5 hits, or fewer than 2 misses with a
   score). The page shows: `مفيش حاجة مقترحة دلوقتي — البوت بيتعلم من تشغيله.`
2. **A proposal** — one card. Two buttons: `موافق` and `لا`.
3. **Needs a new picture, no frame kept** — the module knows the step is failing but there is no
   crop to show. The card shows the step and the sentence `الخطوة محتاجة صورة جديدة — شغّل الحدث مرة والصورة هتتحفظ.` with a single button `تمام`. It is information, not a decision: `تمام` dismisses it and writes nothing, and the same sentence is not shown again until the step fails once more.
4. **Accepted** — the card leaves the list. What it wrote: a raised threshold into the step (or into
   the library entry, for a shared step), or a new picture plus the threshold back to what he taught.
   The step's score history is cleared either way: the next run is a new measurement.
5. **Refused** — the card leaves the list. The refusal is remembered against the evidence that
   produced it, so the same numbers do not ask again. They ask again only when they change: a new
   miss, or a number that moves by 0.01 or more.
6. **Expired** — the step was re-taught, or the event was deleted, between the list loading and his
   tap. Nothing is written. The card does not vanish without a word: in its place the list shows once
   `الخطوة دي اتغيرت — المقترح ده مابقاش صالح.` A card that disappears while he is looking at it
   reads as a bug on a page where nothing else moves.

## What a card shows, in order

1. The event's name, then the step's name (the step id is never shown).
2. For a raise: the two numbers as whole percentages, today then proposed, `86% → 88%`, labelled
   `الحد الحالي` and `المقترح`, and the sentence underneath.
3. For a new picture: the old picture and the crop, the same size, side by side, labelled `القديمة`
   and `الجديدة`. Under them the sentence. He is judging whether the crop is the same control, so
   the two must be the same size and nothing may be drawn over them.
4. The evidence in one line: `5 مرات اتلاقت، 2 مرة لأ` — hits and misses, no scores, no ratios.
5. `موافق` and `لا`. Refusing is as easy as accepting, and neither is the default.

## What the page must not do

- Must not show a decimal. A threshold appears as a whole percentage - `86%`, never `0.86` and never
  `0.861` - because that is the number he can read at a glance and it is the one he is being asked
  to agree to. The match score and the ratio are not shown at all, and neither are the raw ledger
  lines: he is judging the line the step runs at and, for a re-cut, the picture.
- Must not offer `موافق على الكل`. A step is accepted one at a time; that is the whole point of the
  bound.
- Must not animate an accepted change as if the bot had learned something. What changed is one
  number in a file, and he chose it.

## The frame a re-cut comes from

Kept at the moment a step fails, as the crop of the taught box only, plus a 180-pixel-wide context
thumbnail - not the full screen. One per step, the newest, replaced on the next failure, deleted when
the proposal is resolved, and dropped after 7 days if it is not. Cap: 40 steps' worth, which is under
a megabyte. A frame that outlives its proposal is a file nothing reads.
