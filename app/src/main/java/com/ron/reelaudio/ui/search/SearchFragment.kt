package com.ron.reelaudio.ui.search

import com.ron.reelaudio.util.observe

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import com.ron.reelaudio.AppGraph
import com.ron.reelaudio.R
import com.ron.reelaudio.data.remote.StationSearchQuery
import com.ron.reelaudio.databinding.FragmentSearchBinding
import com.ron.reelaudio.ui.common.SimpleViewModelFactory

class SearchFragment : Fragment() {
    private var _binding: FragmentSearchBinding? = null
    private val binding get() = _binding!!

    private val viewModel: SearchViewModel by viewModels {
        SimpleViewModelFactory {
            SearchViewModel(
                AppGraph.radioBrowserApi,
                AppGraph.channelInitializer
            )
        }
    }

    private lateinit var countryAdapter: ArrayAdapter<String>

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSearchBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupCountryDropdown()

        binding.importButton.setOnClickListener { importSelectedCountry() }
        binding.searchButton.setOnClickListener { startSearch() }
        bindSearchAction(binding.searchNameInput)
        bindSearchAction(binding.searchCountryInput)
        bindSearchAction(binding.searchLanguageInput)
        bindSearchAction(binding.searchTagInput)
        binding.popularButton.setOnClickListener {
            SearchResultsActivity.launchPopular(requireContext())
        }

        viewModel.countries.observe(viewLifecycleOwner) { countries ->
            countryAdapter.clear()
            countryAdapter.addAll(countries.map { it.label })
            countryAdapter.notifyDataSetChanged()
            val index = viewModel.selectedCountryIndex.value ?: -1
            setCountryText(countries.getOrNull(index)?.label.orEmpty())
            binding.importButton.isEnabled =
                countries.isNotEmpty() && viewModel.initializing.value != true
            updateCountryStatus(countries)
        }
        viewModel.selectedCountryIndex.observe(viewLifecycleOwner) { index ->
            val label = viewModel.countries.value.orEmpty().getOrNull(index)?.label.orEmpty()
            setCountryText(label)
        }
        viewModel.countriesLoading.observe(viewLifecycleOwner) { loading ->
            if (loading) {
                binding.countryStatus.visibility = View.VISIBLE
                binding.countryStatus.text = getString(R.string.discover_loading_countries)
                binding.importButton.isEnabled = false
            } else {
                updateCountryStatus(viewModel.countries.value.orEmpty())
                binding.importButton.isEnabled =
                    viewModel.countries.value.orEmpty().isNotEmpty() &&
                        viewModel.initializing.value != true
            }
        }
        viewModel.initializing.observe(viewLifecycleOwner) { initializing ->
            binding.importButton.isEnabled =
                !initializing && viewModel.countries.value.orEmpty().isNotEmpty()
            binding.initProgressRow.visibility = if (initializing) View.VISIBLE else View.GONE
        }
        viewModel.initProgress.observe(viewLifecycleOwner) { message ->
            binding.initProgressText.text = message.orEmpty()
        }
        viewModel.initResult.observe(viewLifecycleOwner) { result ->
            if (result != null) {
                val message = if (result.ok) {
                    getString(R.string.channel_init_success_fmt, result.count)
                } else {
                    getString(R.string.channel_init_failed) + ": " + result.error
                }
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
                viewModel.consumeInitResult()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.loadCountries()
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden) viewModel.loadCountries()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun setupCountryDropdown() {
        countryAdapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_list_item_1,
            mutableListOf()
        )
        binding.countryInput.setAdapter(countryAdapter)
        binding.countryInput.setOnClickListener {
            if (countryAdapter.count > 0) binding.countryInput.showDropDown()
        }
        binding.countryInput.setOnItemClickListener { _, _, position, _ ->
            viewModel.selectCountry(position)
            val imm = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE)
                as InputMethodManager
            imm.hideSoftInputFromWindow(binding.countryInput.windowToken, 0)
        }
    }

    private fun setCountryText(label: String) {
        if (binding.countryInput.text?.toString() == label) return
        binding.countryInput.setText(label, false)
    }

    private fun updateCountryStatus(countries: List<CountryOption>) {
        if (viewModel.countriesLoading.value == true) return
        if (countries.isEmpty()) {
            binding.countryStatus.visibility = View.VISIBLE
            binding.countryStatus.text = getString(R.string.discover_no_countries)
        } else {
            binding.countryStatus.visibility = View.GONE
        }
    }

    private fun bindSearchAction(input: TextView) {
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                startSearch()
                true
            } else {
                false
            }
        }
    }

    private fun importSelectedCountry() {
        val index = viewModel.selectedCountryIndex.value ?: -1
        val country = viewModel.countries.value.orEmpty().getOrNull(index)
        if (country == null) {
            Toast.makeText(requireContext(), R.string.discover_no_countries, Toast.LENGTH_SHORT).show()
            return
        }
        viewModel.initializeChannels(country.code)
    }

    private fun startSearch() {
        val query = StationSearchQuery(
            name = binding.searchNameInput.text?.toString()?.trim().orEmpty(),
            country = binding.searchCountryInput.text?.toString()?.trim().orEmpty(),
            language = binding.searchLanguageInput.text?.toString()?.trim().orEmpty(),
            tag = binding.searchTagInput.text?.toString()?.trim().orEmpty()
        )
        if (query.isEmpty()) {
            Toast.makeText(requireContext(), R.string.discover_query_empty, Toast.LENGTH_SHORT).show()
            return
        }
        val imm = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        requireActivity().currentFocus?.let {
            imm.hideSoftInputFromWindow(it.windowToken, 0)
        }
        SearchResultsActivity.launch(requireContext(), query)
    }
}
