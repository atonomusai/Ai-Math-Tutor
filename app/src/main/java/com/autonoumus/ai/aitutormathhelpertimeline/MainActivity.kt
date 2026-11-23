package com.autonoumus.ai.aitutormathhelpertimeline

import android.content.Context
import android.graphics.Color
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.DesignScale
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ActivityMainBinding
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    /** Same proportions as Figma on every screen size (see DesignScale). */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(DesignScale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // The design is dark-only: light system bar icons on a black background.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Keep screens clear of the status bar, navigation bar and keyboard. Edge-to-edge
        // switches off the old adjustResize behaviour, so the keyboard height (IME inset) is
        // added here: the message bar and every form then sit right above the keyboard.
        // WindowInsetsCompat reports the keyboard on all versions (Android 6 to 16+).
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
            insets
        }
    }
}
