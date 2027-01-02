package com.pisces312.streamclip.ui

import android.os.Bundle
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.appbar.MaterialToolbar
import com.pisces312.streamclip.BaseActivity
import com.pisces312.streamclip.R
import com.pisces312.streamclip.fragment.AudioCompressFragment

/** Reuse the existing audio compression form for a real history output. */
class HistoryAudioCompressActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val toolbar = MaterialToolbar(this).apply {
            title = getString(R.string.history_reuse_audio_compress)
            setNavigationIcon(R.drawable.ic_back)
            setNavigationOnClickListener { finish() }
        }
        root.addView(toolbar, LinearLayout.LayoutParams(-1, -2))
        val frame = FrameLayout(this).apply { id = R.id.history_audio_compress_container }
        root.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }
        ViewCompat.requestApplyInsets(root)
        if (savedInstanceState == null) {
            val fragment = AudioCompressFragment().apply {
                arguments = Bundle().apply { putString(AudioCompressFragment.ARG_HISTORY_URI, intent.getStringExtra(EXTRA_URI)) }
            }
            supportFragmentManager.beginTransaction().replace(frame.id, fragment).commit()
        }
    }
    companion object { const val EXTRA_URI = "history_audio_compress_uri" }
}
