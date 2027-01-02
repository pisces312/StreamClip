package com.pisces312.streamclip.adapter

import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.pisces312.streamclip.fragment.TrimSimpleFragment
import com.pisces312.streamclip.fragment.Trim2Fragment
import com.pisces312.streamclip.fragment.MergeFragment
import com.pisces312.streamclip.fragment.ExtractFragment
import com.pisces312.streamclip.fragment.CompressFragment
import com.pisces312.streamclip.fragment.AudioCompressFragment
import com.pisces312.streamclip.fragment.CustomCommandFragment
import com.pisces312.streamclip.fragment.AudioEditorFragment
import com.pisces312.streamclip.fragment.MetadataFragment
import com.pisces312.streamclip.fragment.SettingsTabFragment

class MainPagerAdapter(
    activity: FragmentActivity,
    initialOrder: List<String>
) : FragmentStateAdapter(activity) {

    private var tabOrder = initialOrder.toList()

    // Stable IDs retain existing fragments when the user changes their tab order.
    override fun getItemId(position: Int): Long = tabOrder[position].hashCode().toLong()
    override fun containsItem(itemId: Long): Boolean = tabOrder.any { it.hashCode().toLong() == itemId }

    fun updateOrder(order: List<String>) {
        if (tabOrder == order) return
        tabOrder = order.toList()
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = tabOrder.size

    override fun createFragment(position: Int): Fragment {
        return when (tabOrder[position]) {
            "trim" -> TrimSimpleFragment()
            "trim2" -> Trim2Fragment()
            "merge" -> MergeFragment()
            "extract" -> ExtractFragment()
            "compress" -> CompressFragment()
            "audio_compress" -> AudioCompressFragment()
            "audio_editor" -> AudioEditorFragment()
            "custom" -> CustomCommandFragment()
            "metadata" -> MetadataFragment()
            "settings" -> SettingsTabFragment()
            else -> throw IllegalArgumentException("Invalid tab: ${tabOrder[position]}")
        }
    }
}
