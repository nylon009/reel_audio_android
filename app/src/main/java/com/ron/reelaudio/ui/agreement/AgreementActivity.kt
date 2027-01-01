package com.ron.reelaudio.ui.agreement

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.ron.reelaudio.R
import com.ron.reelaudio.databinding.ActivityAgreementBinding

class AgreementActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding = ActivityAgreementBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(R.string.agreement_title)
        binding.agreementContent.text = getString(R.string.agreement_content)
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}
