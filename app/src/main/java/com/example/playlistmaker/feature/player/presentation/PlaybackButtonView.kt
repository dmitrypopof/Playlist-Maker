package com.example.playlistmaker.feature.player.presentation

import android.content.Context
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import androidx.annotation.AttrRes
import androidx.annotation.StyleRes
import com.example.playlistmaker.R

class PlaybackButtonView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    @AttrRes defStyleAttr: Int = 0,
    @StyleRes defStyleRes: Int = 0,
) : View(context, attrs, defStyleAttr, defStyleRes) {

    private val playDrawable: Drawable?
    private val pauseDrawable: Drawable?

    private var isPlaying: Boolean = false

    init {
        isClickable = true
        isFocusable = true
        context.theme.obtainStyledAttributes(
            attrs,
            R.styleable.PlaybackButtonView,
            defStyleAttr,
            defStyleRes
        ).apply {
            try {
                playDrawable = getDrawable(R.styleable.PlaybackButtonView_playIconResId)
                pauseDrawable = getDrawable(R.styleable.PlaybackButtonView_pauseIconResId)
            } finally {
                recycle()
            }
        }
        updateContentDescription()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        playDrawable?.setBounds(0, 0, w, h)
        pauseDrawable?.setBounds(0, 0, w, h)
    }

    override fun onDraw(canvas: Canvas) {
        val drawableToDraw = if (isPlaying) pauseDrawable else playDrawable
        drawableToDraw?.draw(canvas)
    }


    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                return true
            }

            MotionEvent.ACTION_UP -> {
                performClick()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        toggleState()
        return super.performClick()
    }

    override fun getAccessibilityClassName(): CharSequence {
        return Button::class.java.name
    }

    fun toggleState() {
        isPlaying = !isPlaying
        updateContentDescription()
        invalidate()
    }

    fun setPlaying(playing: Boolean) {
        if (isPlaying != playing) {
            isPlaying = playing
            updateContentDescription()
            invalidate()
        }
    }

    private fun updateContentDescription() {
        contentDescription = context.getString(
            if (isPlaying) R.string.playback_button_pause else R.string.playback_button_play
        )
    }
}