package world.mayo.browser

import android.app.AlertDialog
import android.app.PictureInPictureParams
import android.content.res.Configuration
import android.media.AudioManager
import android.os.Bundle
import android.view.*
import android.widget.Button
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import kotlin.math.abs

class PlayerActivity : ComponentActivity() {
    private var player: ExoPlayer? = null
    private lateinit var view: PlayerView
    private lateinit var speed: Button
    private val url by lazy { intent.getStringExtra("url").orEmpty() }
    private val incognito by lazy { intent.getBooleanExtra("private", false) }
    private val positions by lazy { getSharedPreferences("positions", 0) }

    private var failed = false

    override fun finish() {
        setResult(RESULT_OK, android.content.Intent().putExtra("position", player?.currentPosition ?: 0L).putExtra("failed", failed))
        super.finish()
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        title = intent.getStringExtra("title").orEmpty()
        // Back must go through finish() so the position reaches the page.
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = finish()
        })
        window.applyRefresh(getSharedPreferences("mayo", 0).getInt("hz", 0))
        if (url.isEmpty()) return finish()
        val headers = listOf("User-Agent", "Referer", "Cookie")
            .mapNotNull { k -> intent.getStringExtra(k)?.takeIf { it.isNotEmpty() }?.let { k to it } }.toMap()
        val source = DefaultHttpDataSource.Factory().setDefaultRequestProperties(headers)
        val p = ExoPlayer.Builder(this).setMediaSourceFactory(DefaultMediaSourceFactory(source)).build()
        player = p
        view = PlayerView(this).apply { player = p; keepScreenOn = true }
        speed = Button(this).apply {
            text = "1.0x"
            setOnClickListener {
                val all = floatArrayOf(.25f, .5f, .75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f)
                AlertDialog.Builder(this@PlayerActivity)
                    .setItems(all.map { "${it}x" }.toTypedArray()) { _, i -> p.setPlaybackSpeed(all[i]); text = "${all[i]}x" }
                    .show()
            }
        }
        view.setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { speed.visibility = it })
        gestures()
        val root = FrameLayout(this)
        root.addView(view)
        root.addView(speed, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply { setMargins(0, 96, 48, 0) })
        setContentView(root)
        p.setMediaItem(MediaItem.fromUri(url))
        val handoff = intent.getBooleanExtra("handoff", false)
        val last = if (handoff) intent.getLongExtra("start", 0) else if (incognito) 0L else positions.getLong(url, 0)
        if (handoff) p.addListener(object : androidx.media3.common.Player.Listener {
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) { failed = true; finish() }
        })
        if (last > 0) p.seekTo(last)
        p.prepare()
        p.play()
    }

    private fun gestures() {
        val audio = getSystemService(AudioManager::class.java)
        val stream = AudioManager.STREAM_MUSIC
        var mode = 0
        var from = 0L
        var volume = 0
        var light = .5f
        var held = 0f
        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean {
                mode = 0
                from = player?.currentPosition ?: 0
                volume = audio.getStreamVolume(stream)
                light = window.attributes.screenBrightness.takeIf { it >= 0 } ?: .5f
                return true
            }
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (view.isControllerFullyVisible) view.hideController() else view.showController()
                return true
            }
            override fun onDoubleTap(e: MotionEvent): Boolean {
                player?.let { it.seekTo(it.currentPosition + if (e.x < view.width / 2) -10_000 else 10_000) }
                return true
            }
            override fun onLongPress(e: MotionEvent) {
                player?.let { held = it.playbackParameters.speed; it.setPlaybackSpeed(2f) }
            }
            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
                val start = e1 ?: return false
                val x = e2.x - start.x
                val y = start.y - e2.y
                if (mode == 0) mode = if (abs(x) > abs(y)) 1 else if (start.x < view.width / 2) 2 else 3
                when (mode) {
                    1 -> player?.seekTo((from + (x / view.width * 90_000).toLong()).coerceAtLeast(0))
                    2 -> window.attributes = window.attributes.apply { screenBrightness = (light + y / view.height).coerceIn(.01f, 1f) }
                    else -> {
                        val max = audio.getStreamMaxVolume(stream)
                        audio.setStreamVolume(stream, (volume + y / view.height * max).toInt().coerceIn(0, max), AudioManager.FLAG_SHOW_UI)
                    }
                }
                return true
            }
        })
        view.setOnTouchListener { _, e ->
            if (held > 0 && (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL)) {
                player?.setPlaybackSpeed(held)
                held = 0f
            }
            detector.onTouchEvent(e)
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (player?.isPlaying == true) runCatching { enterPictureInPictureMode(PictureInPictureParams.Builder().build()) }
    }

    override fun onPictureInPictureModeChanged(inPip: Boolean, config: Configuration) {
        super.onPictureInPictureModeChanged(inPip, config)
        view.useController = !inPip
        speed.visibility = if (inPip) View.GONE else View.VISIBLE
    }

    override fun onStop() {
        super.onStop()
        player?.let {
            if (!incognito && !it.isCurrentMediaItemLive) {
                val done = it.duration > 0 && it.currentPosition > it.duration - 5000
                positions.edit().apply { if (done) remove(url) else putLong(url, it.currentPosition) }.apply()
            }
            it.pause()
        }
    }

    override fun onDestroy() { player?.release(); super.onDestroy() }
}
