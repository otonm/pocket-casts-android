package au.com.shiftyjelly.pocketcasts

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import au.com.shiftyjelly.pocketcasts.databinding.FragmentAutomotiveSettingsBinding
import au.com.shiftyjelly.pocketcasts.views.fragments.BaseFragment
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class AutomotiveSettingsFragment : BaseFragment() {

    private lateinit var binding: FragmentAutomotiveSettingsBinding

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        binding = FragmentAutomotiveSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }
}
