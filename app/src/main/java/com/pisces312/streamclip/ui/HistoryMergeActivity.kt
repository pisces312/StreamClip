package com.pisces312.streamclip.ui

import android.os.Bundle
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.appbar.MaterialToolbar
import com.pisces312.streamclip.BaseActivity
import com.pisces312.streamclip.R
import com.pisces312.streamclip.fragment.MergeFragment

/** Private entry using the existing merge UI and its normal validation/processing. */
class HistoryMergeActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val toolbar = MaterialToolbar(this).apply {
            title = getString(R.string.history_reuse_merge)
            setNavigationIcon(R.drawable.ic_back)
            setNavigationOnClickListener { finish() }
        }
        root.addView(toolbar, LinearLayout.LayoutParams(-1, -2))
        val frame = FrameLayout(this).apply { id = R.id.history_merge_container }
        root.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }
        ViewCompat.requestApplyInsets(root)
        if (savedInstanceState == null) {
            val fragment = MergeFragment().apply {
                arguments = Bundle().apply { putStringArrayList(MergeFragment.ARG_HISTORY_URIS, intent.getStringArrayListExtra(EXTRA_URIS)) }
            }
            supportFragmentManager.beginTransaction().replace(frame.id, fragment).commit()
        }
    }

    companion object { const val EXTRA_URIS = "history_merge_uris" }
}
