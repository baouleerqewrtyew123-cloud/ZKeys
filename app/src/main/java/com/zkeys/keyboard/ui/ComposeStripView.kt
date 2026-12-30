package com.zkeys.keyboard.ui

import android.content.Context
import android.view.View
import android.widget.FrameLayout
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.zkeys.keyboard.StripView
import com.zkeys.keyboard.Theme

/**
 * Android-View обёртка над Compose-панелью подсказок.
 *
 * Повторяет публичный API старого Canvas-класса StripView (listener, theme,
 * fixLabel, busy, setSuggestions), поэтому её можно поставить в тот же
 * LinearLayout без переписывания сервиса.
 */
class ComposeStripView(ctx: Context) : FrameLayout(ctx) {

    private val owner = ImeLifecycleOwner()
    private val compose = ComposeView(ctx)
    private val state = mutableStateOf(SuggestionStripState())

    var listener: StripView.Listener? = null

    var theme: Theme = Theme()
        set(v) {
            field = v
            applyTheme()
        }

    var fixLabel: String?
        get() = state.value.fixLabel
        set(v) {
            state.value = state.value.copy(fixLabel = v)
        }

    var busy: Boolean
        get() = state.value.busy
        set(v) {
            state.value = state.value.copy(busy = v)
        }

    init {
        // ComposeView в IME не живёт в Activity, поэтому владельцев жизненного цикла
        // выставляем вручную прямо на ComposeView.
        compose.setViewTreeLifecycleOwner(owner)
        compose.setViewTreeSavedStateRegistryOwner(owner)
        compose.setViewTreeViewModelStoreOwner(owner)
        compose.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        compose.setContent {
            SuggestionStrip(
                state = state.value,
                onSuggestion = { listener?.onSuggestion(it) },
                onMenu = { listener?.onMenu() },
                onAi = { listener?.onAi() },
                onFix = { listener?.onFix() },
                onEmoji = { listener?.onEmoji() }
            )
        }
        addView(compose, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        applyTheme()
    }

    /**
     * Совместимый со StripView метод: list[0] — центральный (самый вероятный),
     * list[1] и list[2] — боковые альтернативы.
     */
    fun setSuggestions(list: List<String>, typedFirst: Boolean) {
        state.value = state.value.copy(
            center = list.getOrNull(0),
            left = list.getOrNull(1),
            right = list.getOrNull(2),
            typedFirst = typedFirst
        )
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // Окно IME — это Dialog (SoftInputWindow). Compose ищет ViewTree*Owner
        // от корня окна (parentPanel/decorView), а не от нашего ComposeView,
        // поэтому вешаем владельцев на rootView ДО того, как приаттачится
        // дочерний ComposeView (onAttachedToWindow родителя вызывается раньше).
        val root = rootView
        root.setViewTreeLifecycleOwner(owner)
        root.setViewTreeSavedStateRegistryOwner(owner)
        root.setViewTreeViewModelStoreOwner(owner)
    }

    private fun applyTheme() {
        val t = theme
        state.value = state.value.copy(
            colors = StripColors(
                text = t.color("keyText"),
                hint = t.color("specialText"),
                accent = t.color("accent"),
                pillBg = t.color("pillBg"),
                pillText = t.color("pillText"),
                pressed = t.color("keyBgPressed"),
                border = t.color("border")
            ),
            fontSizeSp = t.num("stripSize"),
            barHeightDp = t.num("barH")
        )
        requestLayout()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        val h = (state.value.barHeightDp * resources.displayMetrics.density * 1.1f).toInt().coerceAtLeast(1)
        compose.measure(
            MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
        )
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        compose.layout(0, 0, right - left, bottom - top)
    }

    /** Вызывается сервисом при уничтожении клавиатуры. */
    fun destroy() {
        owner.destroy()
    }
}

/**
 * Минимальный LifecycleOwner + ViewModelStoreOwner + SavedStateRegistryOwner
 * для ComposeView внутри InputMethodService (там нет Activity).
 */
private class ImeLifecycleOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {

    private val registry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val controller = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = registry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = controller.savedStateRegistry

    init {
        controller.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun destroy() {
        registry.currentState = Lifecycle.State.DESTROYED
        store.clear()
    }
}
