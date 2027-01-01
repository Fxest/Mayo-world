package world.mayo.browser

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView

class PlayerActivity : ComponentActivity() {
    private var player: ExoPlayer? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val url = intent.getStringExtra("url") ?: return finish()
        val headers = listOf("User-Agent", "Referer", "Cookie")
            .mapNotNull { k -> intent.getStringExtra(k)?.takeIf { it.isNotEmpty() }?.let { k to it } }.toMap()
        val source = DefaultHttpDataSource.Factory().setDefaultRequestProperties(headers)
        val p = ExoPlayer.Builder(this).setMediaSourceFactory(DefaultMediaSourceFactory(source)).build()
        player = p
        setContentView(PlayerView(this).apply { player = p; keepScreenOn = true })
        p.setMediaItem(MediaItem.fromUri(url))
        p.prepare()
        p.play()
    }

    override fun onStop() { super.onStop(); player?.pause() }
    override fun onDestroy() { player?.release(); super.onDestroy() }
}
