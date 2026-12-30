package com.fishbot.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.view.View

/**
 * The one place a surface asks for what it should look like.
 *
 * Every window the app draws - the pages, the overlay bubble, the bubble's panel, the 303 mark -
 * asks here for the field, the material and the state colour, instead of each one painting its own
 * copy. That is the rule that came out of the settings page coming out in two different materials in
 * two different blocks: one material, referenced from one place.
 */
object Surface {

    /** The states the app can be in. Nothing draws a state it did not get from here. */
    enum class State { REST, RUNNING, RECORDING, PAUSED, FAILURE }

    /** The state the app is in right now, read from the capture service. */
    fun state(): State = when {
        !com.fishbot.capture.CaptureService.running -> State.REST
        com.fishbot.capture.CaptureService.paused -> State.PAUSED
        com.fishbot.capture.CaptureService.recording -> State.RECORDING
        else -> State.RUNNING
    }

    /**
     * The colour that means this state, on the mark, on the bubble, in the panel header. The values
     * come from the one system file, IosFullSystemComplete.kt, so a state can never be a different
     * colour in two places.
     */
    fun stateColor(context: Context, state: State): Int = when (state) {
        State.REST -> com.iosfeel.IosColors.textSecondary(context)
        State.RUNNING -> com.iosfeel.IosColors.green(context)
        State.RECORDING -> com.iosfeel.IosColors.green(context)
        State.PAUSED -> com.iosfeel.IosColors.ORANGE_DARK
        State.FAILURE -> com.iosfeel.IosColors.red(context)
    }

    /**
     * The overlay's fill: the app's dark glass held back enough that the game shows through it, but
     * a notch firmer than the pages so the panel stays easy to read over whatever is behind it.
     */
    val PANEL_FILL = 0xC21A1A1A.toInt()

    /**
     * The card, as the reference has it: a flat dark translucency with no inner sheen at all, and a
     * single hairline edge that carries the light. The fill is one value top to bottom on purpose -
     * a gradient inside the card is what read as a shine sitting on the glass.
     */
    /** His table, locked: card fill 76%, secondary 68%, pressed 85% while touched. */
    // Water glass, not near-black: a light scrim over the field. On his screen #C2181A1F read as a
    // black page with faint shapes, so the fill is a translucent white now - visible, but quiet.
    // Black glass, as he corrected: the surface is near-black and the shape reads from its rim and
    // the soft corner light, not from the fill being lighter than the field.
    @JvmField
    var ROW_FILL = 0x9E1A1A1A.toInt()
    // Not ROW_FILL itself: the body has to darken away from the light or the face is flat. This was
    // literally the same colour, which is why every row was an outline with no face.
    private val ROW_FILL_BOTTOM get() = darkened(ROW_FILL, 0.86f)

    /**
     * The card's body: one step fuller than a row's.
     *
     * He asked for home's tiles and boxes to read with the 303 card's presence rather than as row
     * fills. Same material, same rim, same specular - a fuller body, so a card stands further off
     * the page than a row does. Opt-in: only the callers that ask for it get it, so no other page
     * changes.
     */
    // Measured, not guessed: at 0xB81A1A1A and at 0xC2222226 the card regions came out 8 to 11
    @JvmField
    var SECONDARY_FILL = 0x7A1E1E1E.toInt()
    private var PRESSED_FILL = 0xD9272727.toInt()
    /** The selected segment of a segmented control: the same body, fuller. */
    private var SELECTED_FILL = 0xCC2E2E2E.toInt()
    // A little stronger than the table's 0x2E/0x0D: on a black field the rim is what draws the shape.
    // A disc in daylight: the ring was 24% white, which is nothing on a white card, so the state
    // control on every permission card vanished when the cards turned. The day ring is ink.
    // Night: the edge his references measure at (121,122,126) on a (35,38,45) fill. Day: ink.
    private val RIM_TOP: Int get() = if (day) 0x33000000 else 0xB3797A7E.toInt()
    /** The disc's own fill in daylight, so a plain holder is not white on white. */
    private val DISC_FILL_DAY = 0xFFE6EAEF.toInt()
    // The bottom edge used to be the same white at 8%, which is invisible against a dark page: the
    // surface then has a lit top and no bottom, so it reads as a hole cut in the screen rather than
    // as an object standing on it. The bottom is now a dark line - the edge turning away from the
    // light - so every surface has an edge on both sides of its own body.
    private const val RIM_BOTTOM = 0x59000000
    /**
     * His own numbers: a vertical gradient from #1AFFFFFF at the top edge to nothing by 35% of the
     * card's height, full width, with no radial anywhere.
     */
    @JvmField
    var SPECULAR = 0x4FFFFFFF

    /** One rounding language for every rounded surface: 0.24 of the shorter side, capped. */
    private const val ROUNDING_FRACTION = 0.24f
    private const val MAX_ROUNDING_DP = 34f

    /** The hero card's corner radius, used unchanged by every card in Style 1. */
    private const val HERO_RADIUS_DP = 28f

    /** The glass card's rim, the hero's own: bright at the top, half at the bottom. */
    private const val GLASS_RIM_TOP = 0xCCFFFFFF.toInt()
    private const val GLASS_RIM_BOTTOM = 0x66000000

    /** Pressing a glass card brightens it; pressing a flat card fills it. */
    private fun pressedFill(): Int = if (Chrome.glass()) 0x1FFFFFFF else PRESSED_FILL

    /** The reference's gold, for the one control that is active. */
    const val GOLD = 0xFFD4AF37.toInt()

    /** The kit's continuous corner for a row, and a calmer one for a tall panel. */
    // His latest measure: a corner should span about 0.25 of the card's height, the same softness as
    // the 303 badge, so the radii sit at 24dp on the 64dp rows and KPI tiles, 26dp on the cards and
    // 16dp on the inner buttons.
    /**
     * The radius every plain row on a page is drawn at. It is public because the gold cards are
     * built from it too: one family of corners, read from the rows rather than chosen again.
     *
     * 22dp, one corner for every card: a card 56dp tall with a 28dp corner is a pill, and the audit's
     * two numbers - 30 for a card and 28 for a row - were two names for the same corner on cards that
     * were the same height. One number now, so they cannot drift apart again.
     */
    const val ROW_RADIUS_DP = 22f
    private const val KPI_RADIUS_DP = ROW_RADIUS_DP

    /** The one card radius: the same corner on a plain row and on a tall panel. */
    const val CARD_RADIUS_DP = ROW_RADIUS_DP
    private const val ICON_RADIUS_DP = 14f

    /**
     * The row material: a normal rectangle, corners rounded a little, one fill and a two-tone edge.
     * The corner radius is small on purpose - he asked for a plain rounded rectangle, not a pill -
     * and the edge is drawn inside the bounds so nothing is ever clipped at a corner.
     */
    // One drawable, not a state list: a StateListDrawable was swallowing the top light on the rows,
    // and the press is answered by the spring anyway. The light is the same on every card.
    /**
     * The page material in the theme the app is wearing.
     *
     * Called once, before any page is built, from the same place the night flag is set. The fills
     * are the night ones in values and the day ones here; nothing is a tint of the other, because a
     * tinted night fill on a light ground is a card he cannot see. The day numbers are the UI
     * track's: white at 70% for a card, white at 80% for a control, and a pressed state that is a
     * shade of the same white rather than the night's near-black.
     */
    /** Whether the page material is on the light ground. Set once from the theme. */
    @Volatile
    var day: Boolean = false
        private set

    fun applyTheme(day: Boolean) {
        this.day = day
        if (day) {
            ROW_FILL = 0xB3FFFFFF.toInt()
            SECONDARY_FILL = 0xCCFFFFFF.toInt()
            SELECTED_FILL = 0xE6FFFFFF.toInt()
            PRESSED_FILL = 0x99FFFFFF.toInt()
        } else {
            // The spec's card fill, translucent so the game behind the page reads through the card
            // and not only around it: #C2181A1F is 76% of (24,26,31), which over a bright frame
            // still lands near #232429 and over a dark one goes deeper than it. Opaque #232429 is
            // what made the backdrop stop at the card's edge.
            ROW_FILL = 0xDE2C2C31.toInt()
            SECONDARY_FILL = 0x7A1C1E24.toInt()
            SELECTED_FILL = 0xCC2A2E38.toInt()
            PRESSED_FILL = 0xD924272F.toInt()
        }
    }

    fun row(context: Context): Drawable =
        glass(context, SlabFace(context.resources.displayMetrics.density, ROW_RADIUS_DP), ROW_RADIUS_DP)

    /**
     * The body with the page's frost under it, at the body's own radius.
     *
     * «كل حاجه نفس الحاجه»: home's cards were the only ones with the capture under them, so every
     * card off home was a translucent fill with a rim and nothing behind it. One place decides now:
     * a row, a card, the way back, a pill's body - they all come through here, so a surface cannot
     * quietly be the fake one.
     */
    private fun glass(context: Context, body: SlabFace, radiusDp: Float): Drawable =
        FrostCard(body, radiusDp * context.resources.displayMetrics.density)

    /**
     * A card: the locked body at the card radius.
     *
     * The slab is now the app's one card material - the same four parts home was signed off with
     * (lit top ramp, specular, a 3dp side along the bottom edge, a brighter top rim), dark metal,
     * so a page that draws a card does not have to invent its own body. Gold stays the 303 card's
     * own, and is not asked for here.
     */
    fun card(context: Context): Drawable =
        glass(context, SlabFace(context.resources.displayMetrics.density, CARD_RADIUS_DP), CARD_RADIUS_DP)

    /**
     * A surface that floats over the list, in the same material at a heavier weight.
     *
     * His rule: «خليهم مجسمين اكتر من اللي واقفين» - the floating pieces carry more body than the
     * resting ones so they are told apart at a glance. Same slab, same glass, same page blur: a 6dp
     * side instead of 3, a rim one step brighter, and the caller gives it 10dp of elevation for the
     * drop. A pressed one sinks to a 2dp side, so it still goes down under the finger.
     *
     * The blur is not part of the difference on purpose: the page has one node and one radius,
     * recorded once per frame, and a second radius would mean a second node and a second full-page
     * recording - the expensive half of the glass path - to buy a difference nobody would name.
     *
     * Opaque, because a floating piece crosses the list: a row reading through the pill's words is
     * worse than a heavier pill.
     */
    fun floating(context: Context, radiusDp: Float = 28f): Drawable = stateful(
        context,
        floatingShape(context, radiusDp, pressed = false),
        floatingShape(context, radiusDp, pressed = true)
    )

    private fun floatingShape(context: Context, radiusDp: Float, pressed: Boolean): Drawable {
        val d = context.resources.displayMetrics.density
        return GlassButton(
            SlabFace(
                d,
                radiusDp,
                true,
                thicknessDp = if (pressed) 2f else 6f,
                // Further off the page, so the light falls away faster: the same construction at a
                // different distance, not a second material.
                //
                // The face is lifted off the defaults because it was measured, not guessed. On his
                // phone the floating pill's face read 64 at the top and 44 at the bottom while the
                // band it stands in read 55: the lower half of the button was darker than the
                // surface under it, so it read as a dip rather than a piece he can press, and the
                // only thing saying "raised" was one rim. The structure is untouched - same side,
                // same three stops, same rims - and every stop moves up so the darkest one stays
                // above the band it floats over.
                faceTopColor = if (pressed) 0xE6383A40.toInt() else 0xE64D4E54.toInt(),
                faceMidColor = if (pressed) 0xE62E3036.toInt() else 0xE63E3F44.toInt(),
                faceBottomColor = if (pressed) 0xE61C1E22.toInt() else 0xE6282A2E.toInt(),
                rimTop = 0xE6FFFFFF.toInt(),
                rimBottom = 0x33FFFFFF
            )
        )
    }

    /** A KPI card: 68% fill, 18dp. */
    fun kpi(context: Context): Drawable =
        material(context, SECONDARY_FILL, KPI_RADIUS_DP, fillBottom = darkened(SECONDARY_FILL, 0.86f), specular = SPECULAR)

    /**
     * The box behind a step's picture: the same slab and the same glass as every other surface.
     *
     * It was the last live caller of the old flat material - a tint with rims, no side, no blur -
     * and on the detail page it is the one thing that read as a painted rectangle: the step's own
     * picture sits in it, and its «?» placeholder is the same box. Small, so it costs one clipped
     * draw of the page's node like every other surface, not a blur of its own.
     */
    fun iconBg(context: Context): Drawable =
        glass(context, SlabFace(context.resources.displayMetrics.density, ICON_RADIUS_DP), ICON_RADIUS_DP)

    /** A control: the same material one step lighter, so "this opens something" reads at a glance. */
    fun control(context: Context): Drawable = button(context)

    /**
     * A pill, from the spec's section 4: Dynamic Island, chips and short controls are 999dp - full
     * round on the short side - not the card's proportion. A short chip with a card radius reads
     * almost square, which is exactly what he caught.
     */
    fun pill(context: Context, fill: Int = SECONDARY_FILL): Drawable = button(context)

    /**
     * THE button. One shape for every button in the app: full round on the short side, the
     * control's fill, one rim, and the pressed fill the chips already had - a button answers a
     * finger, which is the one thing the old control did not do.
     *
     * Cards are not buttons: the 303 card and the row cards keep their own material and corners.
     * The floating back circle is not a button either - it is a circle by his word.
     */
    /**
     * The one button's numbers, so a button cannot be built to a different size on another page.
     *
     * 48dp tall, a pill on its short side, 24dp of air on each side - the tree page's own slab was the
     * shape this is taken from, and it was 28dp of air with a 28dp corner, which is neither a pill nor the
     * same button as anywhere else.
     */
    object ButtonSpec {
        const val HEIGHT_DP = 48
        const val SIDE_DP = 24

        /** A pill: the corner is half the height, which is what makes a 48dp control read as a pill. */
        const val RADIUS_DP = HEIGHT_DP / 2f
    }

    /**
     * The one chip: a small pill that carries a word beside something else - «هش», a guard mark - never a
     * press that starts or changes a run. Two numbers, so a chip on one card cannot be a different size
     * from a chip on the next.
     */
    object ChipSpec {
        const val SIDE_DP = 8
        const val VERTICAL_DP = 2
    }

    fun button(context: Context): Drawable = button(context, selected = false)

    /**
     * The same button, selected. A segmented control is a row of these: same shape, same rim, same
     * body, and the chosen segment is told apart by a fuller fill rather than by being a different
     * kind of object.
     */
    fun button(context: Context, selected: Boolean): Drawable = stateful(
        context,
        buttonShape(context, if (selected) SELECTED_FILL else SECONDARY_FILL),
        buttonShape(context, PRESSED_FILL, pressed = true)
    )

    /** The bottom of the body: the same colour, darker, so the piece turns away from the light. */
    private fun darkened(color: Int, factor: Float): Int {
        val a = android.graphics.Color.alpha(color)
        val r = (android.graphics.Color.red(color) * factor).toInt().coerceIn(0, 255)
        val g = (android.graphics.Color.green(color) * factor).toInt().coerceIn(0, 255)
        val b = (android.graphics.Color.blue(color) * factor).toInt().coerceIn(0, 255)
        return android.graphics.Color.argb(a, r, g, b)
    }

    /** The top rim's light: brighter on a fuller body, so the edge reads on any fill. */
    private fun litFor(fill: Int): Int {
        val a = android.graphics.Color.alpha(fill)
        return if (a > 0x99) 0xB3FFFFFF.toInt() else 0x8CFFFFFF.toInt()
    }

    private fun buttonShape(context: Context, fill: Int, pressed: Boolean = false): Drawable {
        val d = context.resources.displayMetrics.density
        // The same body the cards are built from - a lit top, a face falling away from the light, a
        // visible side along the bottom and one rim - in the button's own fill, and a pill because a
        // button is round on its short side. It used to be RowDrawable: a ramp and two rims with no
        // side at all, which is a painted capsule rather than a piece he can press («الازرار مش مجسمه»).
        //
        // Pressed goes the other way: the side thins from 3dp to 1dp and the face darkens, so the
        // piece sinks under the finger instead of only changing colour. Both are built once and
        // cached in the state list; nothing here runs per frame.
        val face = SlabFace(
            d,
            // A large radius clamps to half the short side: the same pill at 36dp and at 56dp.
            999f,
            false,
            faceTopColor = fill,
            faceMidColor = darkened(fill, if (pressed) 0.62f else 0.82f),
            faceBottomColor = darkened(fill, if (pressed) 0.42f else 0.58f),
            sideColor = darkened(fill, if (pressed) 0.34f else 0.48f),
            thicknessDp = if (pressed) 1f else 3f
        )
        return GlassButton(face)
    }

    /**
     * The gold button: a filled gold row, in the champagne his icon is made of rather than the
     * reference's saturated #D4AF37 - that one at full fill read as muddy olive on a black field.
     * A bright top edge and a darker bottom keep it reading as metal.
     */
    fun goldButton(context: Context): Drawable = material(
        context,
        // Gold as glass, not as paint: the same builder every row uses - one fill, the same
        // two-tone rim, the same specular band - with the fill kept translucent so the black field
        // reads through it and it sits in the same family as the dark cards beside it.
        0xC9D8BA94.toInt(),
        ROW_RADIUS_DP,
        fillBottom = 0x99B08E5F.toInt(),
        specular = 0x4DFFFFFF
    )

    /** The active choice: the same material with the reference gold on its edge. */
    fun gold(context: Context): Drawable = stateful(
        context,
        material(context, 0x1AD4AF37, ROW_RADIUS_DP, rimTop = 0x8CD4AF37.toInt(), rimBottom = 0x8CD4AF37.toInt()),
        material(context, 0x2ED4AF37, ROW_RADIUS_DP, rimTop = 0x8CD4AF37.toInt(), rimBottom = 0x8CD4AF37.toInt())
    )

    /** A plain round dot, for a live indicator. */
    fun dot(context: Context, color: Int): Drawable = material(context, color, -1f, rimTop = 0, rimBottom = 0)

    /** A round holder for an icon. */
    fun disc(context: Context, lit: Boolean): Drawable = FrostCard(
        material(context, if (lit) 0x3DF2D79E else 0x1EFFFFFF, -1f),
        // Half a disc's own short side: the frost is clipped to the same round shape the body draws.
        14f * context.resources.displayMetrics.density
    )

    /** The overlay's surfaces: the same rectangle, a little more rounded, filled to read over a game. */
    fun panel(context: Context, fill: Int = PANEL_FILL, radiusDp: Float = CARD_RADIUS_DP): Drawable =
        material(context, fill, radiusDp, specular = SPECULAR)

    /**
     * The floating panel's material: the flat one, never the glass component. The bubble's job is
     * its behaviour, and the material pass must not reach into a window the app does not own.
     */
    fun overlayPanel(context: Context, fill: Int = PANEL_FILL, radiusDp: Float = CARD_RADIUS_DP): Drawable {
        val d = context.resources.displayMetrics.density
        return RowDrawable(fill, fill, radiusDp * d, RIM_TOP, RIM_BOTTOM, d * 1.0f, SPECULAR)
    }

    /**
     * The floating bubble's material, in the bubble's own night colours, whatever the page theme is.
     *
     * The bubble floats over the game and is deliberately dark: a light pill disappears on a light
     * game. It must not reach the theme by setting the process-wide flag - this object is shared
     * with every activity in the process, so a service setting it would turn the pages behind the
     * bubble night and leave them there. The colours are passed, not looked up.
     */
    fun bubblePanel(
        context: Context,
        radiusDp: Float = 18f
    ): Drawable {
        // The card material the pages use, at the panel's own radius: SlabFace - the lit top ramp, the
        // specular, the 3dp side - inside a FrostCard, which in this window has no page to photograph
        // and so draws the body alone. It replaces RowDrawable, the pre-slab fill with a rim, which is
        // what made the panel read as the old app beside pages that had all moved on.
        //
        // Opaque, unlike a page card: this sheet floats over a game, and a see-through face would let
        // the game's own words read through the panel's. SlabFace takes no colour from the theme, so
        // the bubble stays dark whatever the page theme is - which is the property the material test
        // already holds us to.
        val d = context.resources.displayMetrics.density
        return FrostCard(SlabFace(d, radiusDp, opaque = true), radiusDp * d)
    }

    /**
     * A row inside the bubble's panel: the same body as the sheet, at the row's own radius.
     *
     * On a page a row is [row] - the same slab under the page's frost. Here there is no page behind
     * it, so it is the slab alone, opaque, at a radius that belongs to a 44dp row rather than to the
     * card's 30.
     */
    fun bubbleRow(context: Context, radiusDp: Float = 16f): Drawable {
        val d = context.resources.displayMetrics.density
        return FrostCard(SlabFace(d, radiusDp, opaque = true), radiusDp * d)
    }

    private fun material(
        context: Context,
        fill: Int,
        radiusDp: Float,
        rimTop: Int = RIM_TOP,
        rimBottom: Int = RIM_BOTTOM,
        // The face is lit from above: the body is the fill at the top and the same fill darker at
        // the bottom. Left equal, the surface is a flat fill with a rim around it - which is exactly
        // what the crops show: an outline with no face. The bottom edge added earlier only reads as
        // an edge if there is a face for it to be the edge of.
        fillBottom: Int = darkened(fill, 0.86f),
        specular: Int = 0,
        radiusFraction: Float = 0f
    ): Drawable {
        val d = context.resources.displayMetrics.density
        // A disc is a disc: a dot or an icon holder keeps its fill and its own faint rim, never the
        // card's glass and never a bright ring. A hairline with no rim asked for (a divider) stays
        // a hairline.
        val isDisc = radiusDp < 0f
        // Gold and any custom rim keep their own colour; everything else is the hero's component.
        val plainRim = rimTop == RIM_TOP && rimBottom == RIM_BOTTOM
        val glass = Chrome.glass() && !isDisc && plainRim
        if (glass) {
            // The hero's exact component, unchanged: same layer stack, same light, same rim, same
            // radius as the 303 card. Only the bounds differ.
            return GlassCardDrawable(HERO_RADIUS_DP * d, pressed = fill == 0x1FFFFFFF)
        }
        // In glass mode a card is the tint, not a dark fill. A fill only survives when it is an
        // accent (the gold), a state (pressed) or a colour the caller means (a dot).
        val plain = fill == ROW_FILL || fill == SECONDARY_FILL || fill == PANEL_FILL
        val body = when {
            isDisc && day && plain -> DISC_FILL_DAY
            glass && plain -> 0
            else -> fill
        }
        // Daylight: the card is one value, not a lit ramp. Darkening the bottom of a white card by
        // 14% turned it mid-grey, which is what made a dark label read as light on it - and the
        // same number is what every grey card on every day page was made of.
        // A gentle ramp in daylight, not a flat fill and not the night's 14% drop: a white card that
        // is one value top to bottom reads as a rectangle, which is what he meant by "not
        // dimensional". 6% is enough to see the face and not enough to make it grey again.
        val bodyBottom = if (body == 0) 0 else if (day) darkened(body, 0.94f) else fillBottom
        // A hairline: 1dp at most, so the card is defined by a line and not by a band.
        return RowDrawable(
            body, bodyBottom, radiusDp * d,
            if (glass) GLASS_RIM_TOP else rimTop,
            if (glass) GLASS_RIM_BOTTOM else rimBottom,
            d * 1.0f,
            if (glass) 0 else specular,
            glass,
            d,
            radiusFraction = if (radiusFraction > 0f) radiusFraction else ROUNDING_FRACTION,
            maxRadiusPx = MAX_ROUNDING_DP * d
        )
    }

    /** The pressed fill only while a finger is on it, and no ripple anywhere. */
    private fun stateful(context: Context, rest: Drawable, pressed: Drawable): Drawable =
        android.graphics.drawable.StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), rest)
        }

    /** The round icon holder: a feathered haze, never a hairline. */
    fun disc(lit: Boolean = false): Drawable = SmokeDisc(lit)

    /** The field, for a window that is not a page. */
    fun field(): AppBackdrop = AppBackdrop.field()

    /**
     * Style 3 on everything a screen already built.
     *
     * Any view still wearing a drawable from before the spec is given the spec's surface: the old
     * row, panel and card drawables become the card, the old chips, badges and pills become the inner
     * button. Halos, thumbs and the bottom fog are left alone - they are not cards. Called from every
     * page and from the dialogs, so no screen is half converted.
     */
    fun applyTo(context: Context, root: android.view.View) {
        val cards = listOf(
            com.fishbot.R.drawable.bg_row,
            com.fishbot.R.drawable.bg_row_soft,
            com.fishbot.R.drawable.bg_row_flat,
            com.fishbot.R.drawable.bg_panel,
            com.fishbot.R.drawable.bg_card,
            com.fishbot.R.drawable.bg_card_raised,
            com.fishbot.R.drawable.bg_glass_card
        ).mapNotNull { runCatching { context.resources.getDrawable(it, context.theme).constantState }.getOrNull() }
        val buttons = listOf(
            com.fishbot.R.drawable.bg_chip,
            com.fishbot.R.drawable.bg_pill_stop,
            com.fishbot.R.drawable.bg_pill_resume,
            com.fishbot.R.drawable.bg_rate_selected
        ).mapNotNull { runCatching { context.resources.getDrawable(it, context.theme).constantState }.getOrNull() }

        fun walk(v: android.view.View) {
            val bg = v.background
            val state = bg?.constantState
            if (state != null) {
                when {
                    cards.any { it == state } -> v.background = card(context)
                    buttons.any { it == state } -> v.background = pill(context)
                }
            }
            if (v is android.view.ViewGroup) {
                for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
        }
        walk(root)
        // The cards settle in, staggered, from the same place as the material.
        // The window's own move is playing while the page is built. A stagger on top of it is two
        // animations at once, which is what makes a transition read as a stutter: it waits for the
        // window's 340ms to finish, then settles the cards.
        Motion.settleIn(root, delayMs = PageTransition.ENTER_MS)
    }

    /**
     * A button's body with the page's blur under it.
     *
     * The page is captured once - PageGlass already does that for the card and the bands - and this
     * reads the rectangle that lies behind the button itself, so the frost is real and belongs to
     * this control rather than to a shared slice of the screen. The drawable finds its own view
     * through the callback it is given, walks up to the scroll host, and does nothing at all when
     * either is missing: no capture, no blur, and the button keeps its embossed body.
     */
    private class GlassButton(private val inner: Drawable) : Drawable() {

        private val path = android.graphics.Path()
        private val capsulePath = android.graphics.Path()
        private val capsuleRect = android.graphics.RectF()
        private val src = android.graphics.Rect()
        private val dst = android.graphics.RectF()
        private val paint = android.graphics.Paint(
            android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG
        )
        /** Reused: the button's corner and the page's corner, in window pixels. */
        private val hereAt = IntArray(2)
        private val pageAt = IntArray(2)

        /** The piece's own shape, so the view's elevation can cast its shadow. */
        override fun getOutline(outline: android.graphics.Outline) {
            inner.getOutline(outline)
        }

        private fun hostOf(view: View?): View? {
            var p: android.view.ViewParent? = view?.parent
            while (p != null) {
                val v = p as? View ?: return null
                if (v is android.widget.ScrollView && PageGlass.of(v)?.bitmap != null) return v
                p = v.parent
            }
            return null
        }

        override fun draw(canvas: Canvas) {
            val view = callback as? View
            // Every button answers a press, from the material rather than from the page: the view
            // that wears this drawable is the view that gets the sink, once.
            if (view != null) Press.attach(view)
            // The live blur first: on a page with a backdrop host every button has glass, whether or
            // not it happens to sit inside a scroll view. The capture is the fallback below API 31.
            if (view != null && bounds.width() > 0 && bounds.height() > 0) {
                val backdrop = BackdropHost.of(view)
                if (backdrop != null) {
                    // Reused every frame: a Path and a RectF built inside draw is an allocation a
                    // tight-heap phone can refuse mid-blur, and a refused allocation in draw ends
                    // the process.
                    capsulePath.reset()
                    capsuleRect.set(bounds)
                    val r = minOf(bounds.width(), bounds.height()) / 2f
                    capsulePath.addRoundRect(capsuleRect, r, r, android.graphics.Path.Direction.CW)
                    val capsule = capsulePath
                    // Where the page's origin is on this button's canvas: the node is drawn in the
                    // page's coordinates, and the button's canvas starts at the button's own corner.
                    // Without this every button showed the page's top-left pixels - the same defect
                    // the cards had, in the one place the cards do not cover.
                    view.getLocationInWindow(hereAt)
                    backdrop.getLocationInWindow(pageAt)
                    if (backdrop.drawBlurred(
                            canvas, capsule,
                            (pageAt[0] - hereAt[0]).toFloat(),
                            (pageAt[1] - hereAt[1]).toFloat()
                        )
                    ) {
                        inner.bounds = bounds
                        inner.draw(canvas)
                        return
                    }
                }
            }
            val host = hostOf(view)
            val page = host?.let { PageGlass.of(it)?.bitmap }
            if (view != null && host != null && page != null && !page.isRecycled &&
                view.width > 0 && view.height > 0
            ) {
                view.getLocationInWindow(hereAt)
                host.getLocationInWindow(pageAt)
                val s = PageGlass.SCALE
                val x = ((hereAt[0] - pageAt[0] + host.scrollX) * s).toInt()
                val y = ((hereAt[1] - pageAt[1] + host.scrollY) * s).toInt()
                val w = (view.width * s).toInt().coerceAtLeast(1)
                val h = (view.height * s).toInt().coerceAtLeast(1)
                if (x >= 0 && y >= 0 && x + w <= page.width && y + h <= page.height) {
                    src.set(x, y, x + w, y + h)
                    dst.set(bounds)
                    path.reset()
                    val r = minOf(bounds.width(), bounds.height()) / 2f
                    path.addRoundRect(dst, r, r, android.graphics.Path.Direction.CW)
                    val save = canvas.save()
                    canvas.clipPath(path)
                    canvas.drawBitmap(page, src, dst, paint)
                    canvas.restoreToCount(save)
                }
            }
            inner.bounds = bounds
            inner.draw(canvas)
        }

        override fun setAlpha(alpha: Int) {
            inner.alpha = alpha
        }

        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
            inner.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
    }
}
