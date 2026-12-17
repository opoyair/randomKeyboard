package com.example.randomkeyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView
import java.security.SecureRandom
import java.util.EnumMap
import java.util.Locale

/**
 * Keyboard view whose character keys are placed in random positions.
 *
 * Views are built once per page; a shuffle only relabels existing keys,
 * so reopening the keyboard costs no layout inflation or allocation churn.
 */
@SuppressLint("ViewConstructor")
class RandomKeyboardView(
    context: Context,
    private val listener: Listener,
) : LinearLayout(context) {

    interface Listener {
        fun onText(text: CharSequence)
        fun onDelete()
        fun onEnter()
    }

    enum class Mode { LETTERS, SYMBOLS, NUMPAD }

    private enum class Fn { SHIFT, DELETE, ENTER, SPACE, TO_LETTERS, TO_SYMBOLS }
    private enum class Shift { OFF, ONCE, LOCKED }

    private sealed interface Key { val weight: Float }
    private class Slot(val group: Int, override val weight: Float = 1f) : Key
    private class Text(val text: String, override val weight: Float = 1f) : Key
    private class Func(val fn: Fn, override val weight: Float = 1f) : Key
    private class Gap(override val weight: Float) : Key

    /** Keys whose labels are shuffled among each other. */
    private class Group(val labels: MutableList<String>) {
        val slots = ArrayList<TextView>(labels.size)
    }

    private class Page(val view: LinearLayout, val groups: List<Group>)

    // SecureRandom so the layout can't be predicted from earlier layouts.
    private val rng = SecureRandom()
    private val keyHeight = dp(54)
    private val keyMargin = dp(3)
    private val textColor = Color.WHITE
    private val accentColor = context.getColor(R.color.key_accent)

    private val pages = EnumMap<Mode, Page>(Mode::class.java)
    private val shiftKeys = ArrayList<TextView>(1)
    private var shift = Shift.OFF
    private var lastShiftTap = 0L

    private val deleteRepeater = object : Runnable {
        override fun run() {
            listener.onDelete()
            postDelayed(this, REPEAT_INTERVAL_MS)
        }
    }

    init {
        orientation = VERTICAL
        setBackgroundColor(context.getColor(R.color.keyboard_bg))
        val pad = dp(4)
        setPadding(pad, pad, pad, pad)
        show(Mode.LETTERS) // never render an empty keyboard
    }

    /** Called every time the keyboard opens: new random layout on every page. */
    fun reset(mode: Mode) {
        clearState()
        pages.values.forEach(::shuffle)
        show(mode)
    }

    /** Drops transient state (shift, key repeat) when the keyboard closes. */
    fun clearState() {
        removeCallbacks(deleteRepeater)
        setShift(Shift.OFF)
    }

    private fun show(target: Mode) {
        if (pages[target] == null) {
            val page = build(target)
            pages[target] = page
            addView(page.view, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            shuffle(page)
        }
        for ((mode, page) in pages) {
            page.view.visibility = if (mode == target) VISIBLE else GONE
        }
    }

    private fun shuffle(page: Page) {
        page.groups.forEach { it.labels.shuffle(rng) } // Fisher–Yates
        applyLabels(page)
    }

    private fun applyLabels(page: Page) {
        val upper = shift != Shift.OFF
        for (group in page.groups) {
            group.slots.forEachIndexed { i, view ->
                val label = group.labels[i]
                view.text = if (upper) label.uppercase(Locale.ROOT) else label
            }
        }
    }

    private fun build(mode: Mode): Page {
        val (labelSets, rows) = when (mode) {
            Mode.LETTERS -> listOf(LETTERS) to listOf(
                slots(0, 10),
                listOf<Key>(Gap(0.5f)) + slots(0, 9) + Gap(0.5f),
                listOf<Key>(Func(Fn.SHIFT, 1.5f)) + slots(0, 7) + Func(Fn.DELETE, 1.5f),
                bottomRow(Fn.TO_SYMBOLS),
            )
            Mode.SYMBOLS -> listOf(DIGITS, SYMBOLS) to listOf(
                slots(0, 10),
                slots(1, 10),
                listOf<Key>(Gap(1.5f)) + slots(1, 7) + Func(Fn.DELETE, 1.5f),
                bottomRow(Fn.TO_LETTERS),
            )
            Mode.NUMPAD -> listOf(DIGITS) to listOf(
                slots(0, 3) + Func(Fn.DELETE),
                slots(0, 3) + Text("."),
                slots(0, 3) + Func(Fn.ENTER),
                listOf<Key>(Func(Fn.TO_LETTERS), Text("-")) + slots(0, 1) + Func(Fn.SPACE),
            )
        }

        val groups = labelSets.map { Group(it.toMutableList()) }
        val pageView = LinearLayout(context).apply { orientation = VERTICAL }
        for (row in rows) {
            val rowView = LinearLayout(context).apply { orientation = HORIZONTAL }
            row.forEach { rowView.addView(createKey(it, groups)) }
            pageView.addView(rowView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        groups.forEach { check(it.slots.size == it.labels.size) { "Slot/label mismatch in $mode" } }
        return Page(pageView, groups)
    }

    private fun slots(group: Int, count: Int): List<Key> = List(count) { Slot(group) }

    private fun bottomRow(switchTo: Fn): List<Key> = listOf(
        Func(switchTo, 1.5f), Text(","), Func(Fn.SPACE, 5f), Text("."), Func(Fn.ENTER, 1.5f),
    )

    private fun createKey(key: Key, groups: List<Group>): View {
        if (key is Gap) {
            return Space(context).apply { layoutParams = LayoutParams(0, keyHeight, key.weight) }
        }
        val isFn = key is Func
        val view = TextView(context).apply {
            gravity = Gravity.CENTER
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (isFn) 16f else 22f)
            setBackgroundResource(if (isFn) R.drawable.key_fn else R.drawable.key)
            layoutParams = LayoutParams(0, keyHeight, key.weight).apply {
                setMargins(keyMargin, keyMargin, keyMargin, keyMargin)
            }
        }
        when (key) {
            is Slot -> {
                groups[key.group].slots += view
                view.onTap { onCharacter(view.text) }
            }
            is Text -> {
                view.text = key.text
                view.onTap { listener.onText(key.text) }
            }
            is Func -> bindFunction(view, key.fn)
            is Gap -> Unit
        }
        return view
    }

    private fun bindFunction(view: TextView, fn: Fn) {
        when (fn) {
            Fn.SHIFT -> {
                view.label("⇧", R.string.key_shift)
                shiftKeys += view
                view.onTap(::onShiftTap)
            }
            Fn.DELETE -> {
                view.label("⌫", R.string.key_delete)
                bindDelete(view)
            }
            Fn.ENTER -> {
                view.label("↵", R.string.key_enter)
                view.onTap(listener::onEnter)
            }
            Fn.SPACE -> {
                view.label("space", R.string.key_space)
                view.onTap { listener.onText(" ") }
            }
            Fn.TO_LETTERS -> {
                view.label("ABC", R.string.key_letters)
                view.onTap { show(Mode.LETTERS) }
            }
            Fn.TO_SYMBOLS -> {
                view.label("?123", R.string.key_symbols)
                view.onTap { show(Mode.SYMBOLS) }
            }
        }
    }

    private fun onCharacter(text: CharSequence) {
        listener.onText(text)
        if (shift == Shift.ONCE) setShift(Shift.OFF)
    }

    private fun onShiftTap() {
        val now = SystemClock.uptimeMillis()
        val next = when (shift) {
            Shift.OFF -> Shift.ONCE
            Shift.ONCE -> if (now - lastShiftTap < DOUBLE_TAP_MS) Shift.LOCKED else Shift.OFF
            Shift.LOCKED -> Shift.OFF
        }
        lastShiftTap = now
        setShift(next)
    }

    private fun setShift(value: Shift) {
        if (shift == value) return
        shift = value
        val label = if (value == Shift.LOCKED) "⇪" else "⇧"
        val color = if (value == Shift.OFF) textColor else accentColor
        shiftKeys.forEach {
            it.text = label
            it.setTextColor(color)
        }
        pages[Mode.LETTERS]?.let(::applyLabels)
    }

    /** Backspace deletes once on press and repeats while held. */
    @SuppressLint("ClickableViewAccessibility")
    private fun bindDelete(view: View) {
        view.setOnClickListener { listener.onDelete() } // used by accessibility services
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    listener.onDelete()
                    postDelayed(deleteRepeater, REPEAT_START_MS)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    removeCallbacks(deleteRepeater)
                }
            }
            true
        }
    }

    private fun TextView.label(text: String, descriptionRes: Int) {
        this.text = text
        contentDescription = context.getString(descriptionRes)
    }

    private inline fun View.onTap(crossinline action: () -> Unit) = setOnClickListener {
        it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        action()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

    private companion object {
        const val REPEAT_START_MS = 400L
        const val REPEAT_INTERVAL_MS = 50L
        const val DOUBLE_TAP_MS = 350L

        val LETTERS = ('a'..'z').map(Char::toString)
        val DIGITS = ('0'..'9').map(Char::toString)
        val SYMBOLS = listOf(
            "@", "#", "\$", "%", "&", "-", "+", "(", ")", "/",
            "*", "\"", "'", ":", ";", "!", "?",
        )
    }
}
