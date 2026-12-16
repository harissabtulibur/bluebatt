package com.harissabtulibur.bluebatt

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.harissabtulibur.bluebatt.databinding.ActivityAboutBinding

class AboutActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAboutBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAboutBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.tvAboutVersion.text =
            "Versi ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})"

        binding.btnCheckGithubUpdate.setOnClickListener {
            val intent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://github.com/harissabtulibur/BlueBatt/releases")
            )
            startActivity(intent)
        }

        binding.bottomNavAbout.selectedItemId = R.id.nav_tentang
        binding.bottomNavAbout.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_beranda -> {
                    finish()
                    @Suppress("DEPRECATION")
                    overridePendingTransition(0, 0)
                    true
                }
                R.id.nav_tentang -> true
                else -> false
            }
        }
    }

    override fun onBackPressed() {
        super.onBackPressed()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
